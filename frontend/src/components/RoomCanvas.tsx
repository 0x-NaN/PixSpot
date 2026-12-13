import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent as ReactKeyboardEvent,
  type MouseEvent,
} from "react";
import { Client } from "@stomp/stompjs";
import { driver } from "driver.js";
import "driver.js/dist/driver.css";
import { apiRequest, WS_URL } from "../api";
import { avatarUrl } from "../avatar";
import { drawRoomFloor, drawRoomTexture } from "../room-textures";
import { drawSpecialProp, isSeat, isSolidTile } from "../room-props";
import { isTable, TABLE_ITEMS, tableItems } from "../room-tables";
import { ArcadeModal, type ArcadeGameId } from "./ArcadeModal";
import { FriendsDrawer } from "./FriendsDrawer";
import { DeskCustomizer } from "./DeskCustomizer";
import { useRoomDaylight } from "../room-daylight";
import "./room-ui.css";
import type {
  ArcadeEvent,
  ArcadeScoreEntry,
  ChatEvent,
  FloorTemplateResponse,
  FriendEvent,
  LayoutEvent,
  PlayerState,
  RoomEvent,
  RoomMemberResponse,
  RoomResponse,
  TileItem,
  TileType,
  UserResponse,
  WhisperEvent,
} from "../types";

interface Props {
  token: string;
  room: RoomResponse;
  user: UserResponse;
  onLeave: () => void;
}

interface FeedItem {
  id: string;
  kind: "proximity" | "whisper" | "system";
  label: string;
  text: string;
}

interface TabCycleState {
  candidates: string[];
  index: number;
  lastApplied: string;
}

const TILE_SIZE = 32;
const PROXIMITY_RADIUS = 5;
const BUBBLE_TTL_MS = 5000;
const STEP_COOLDOWN_MS = 320;
const BOT_USER_ID = -1;

const FURNITURE_ITEMS = [
  "single_bed",
  "bookshelf",
  "wardrobe",
  "gaming_desk",
  "sofa_2seat",
  "mini_fridge",
  "guitar_stand",
  "standing_desk",
  "whiteboard",
  "coffee_machine",
  "server_rack",
  "office_chair",
];

const DECOR_ITEMS = [
  "persian_rug",
  "floor_lamp",
  "monstera_plant",
  "beanbag",
  "vinyl_turntable",
  "cat_bed",
  "string_lights",
  "server_mat",
  "matcha_latte",
  "bonsai_pot",
  "pixel_trophy",
  "retro_handheld",
  "desk_lamp",
  "candle",
];

function parseLayout(raw: string): TileItem[] {
  try {
    const parsed = JSON.parse(raw || "[]");
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function drawTile(ctx: CanvasRenderingContext2D, tile: TileItem, daylight: boolean, time: number) {
  const tx = tile.x * TILE_SIZE + 2;
  const ty = tile.y * TILE_SIZE + 2;
  const size = TILE_SIZE - 4;
  if (drawSpecialProp(ctx, tile, TILE_SIZE, daylight)) return;
  const textured = drawRoomTexture(ctx, tile, TILE_SIZE, time);
  if (textured && tile.type !== "DESK") return;

  if (tile.type === "WALL") {
    ctx.fillStyle = "#52525b";
    ctx.fillRect(tx, ty, size, size);
  } else if (tile.type === "DESK") {
    if (!textured) {
      ctx.fillStyle = "#92400e";
      ctx.fillRect(tx, ty + 4, size, size - 8);
    }
    if (tile.meta?.startsWith("desk:")) {
      ctx.fillStyle = "#fef3c7";
      ctx.font = "7px monospace";
      ctx.textAlign = "center";
      ctx.fillText(
        tile.meta.slice(5, 10),
        tile.x * TILE_SIZE + TILE_SIZE / 2,
        tile.y * TILE_SIZE + 19
      );
    }
  } else if (tile.type === "FURNITURE") {
    ctx.fillStyle = "#78350f";
    ctx.strokeStyle = "#d97706";
    ctx.lineWidth = 1;
    ctx.fillRect(tx, ty, size, size);
    ctx.strokeRect(tx, ty, size, size);
    ctx.fillStyle = "#fef3c7";
    ctx.font = "bold 7px monospace";
    ctx.textAlign = "center";
    ctx.fillText(
      (tile.meta || "FURN").slice(0, 5).toUpperCase(),
      tile.x * TILE_SIZE + TILE_SIZE / 2,
      tile.y * TILE_SIZE + 19
    );
  } else if (tile.type === "DECOR") {
    ctx.fillStyle = "rgba(16, 185, 129, 0.14)";
    ctx.strokeStyle = "#10b981";
    ctx.lineWidth = 1;
    ctx.fillRect(tx + 2, ty + 2, size - 4, size - 4);
    ctx.strokeRect(tx + 2, ty + 2, size - 4, size - 4);
    ctx.fillStyle = "#a7f3d0";
    ctx.font = "7px monospace";
    ctx.textAlign = "center";
    ctx.fillText(
      (tile.meta || "DECOR").slice(0, 5),
      tile.x * TILE_SIZE + TILE_SIZE / 2,
      tile.y * TILE_SIZE + 18
    );
  } else if (tile.type === "ARCADE") {
    ctx.fillStyle = "#b45309";
    ctx.strokeStyle = "#f59e0b";
    ctx.lineWidth = 1;
    ctx.fillRect(tx, ty, size, size);
    ctx.strokeRect(tx, ty, size, size);
    ctx.fillStyle = "#fffbeb";
    ctx.font = "bold 7px monospace";
    ctx.textAlign = "center";
    ctx.fillText(
      (tile.meta || "PLAY").slice(0, 6).toUpperCase(),
      tile.x * TILE_SIZE + TILE_SIZE / 2,
      tile.y * TILE_SIZE + 19
    );
  } else if (tile.type === "FOCUS") {
    ctx.fillStyle = "#182230";
    ctx.strokeStyle = "#38bdf8";
    ctx.lineWidth = 1;
    ctx.fillRect(tx, ty, size, size);
    ctx.strokeRect(tx, ty, size, size);
    ctx.fillStyle = "#bae6fd";
    ctx.font = "bold 8px monospace";
    ctx.textAlign = "center";
    ctx.fillText("POD", tile.x * TILE_SIZE + TILE_SIZE / 2, tile.y * TILE_SIZE + 19);
  }
}

const avatarImages = new Map<string, HTMLImageElement>();

function drawAvatar(
  ctx: CanvasRenderingContext2D,
  player: PlayerState,
  drawX: number,
  drawY: number,
  isSelf: boolean,
  shielded: boolean
) {
  const px = drawX * TILE_SIZE + TILE_SIZE / 2;
  const py = drawY * TILE_SIZE + TILE_SIZE / 2;
  const isBot = player.userId === BOT_USER_ID;

  if (shielded) {
    ctx.strokeStyle = "rgba(56, 189, 248, 0.75)";
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.arc(px, py, TILE_SIZE * 0.48, 0, Math.PI * 2);
    ctx.stroke();
  }

  const url = avatarUrl(player.avatarStyle ?? (isBot ? "amber-headphones" : null));
  let image = avatarImages.get(url);
  if (!image) {
    image = new Image();
    image.src = url;
    avatarImages.set(url, image);
  }
  if (image.complete && image.naturalWidth) {
    ctx.imageSmoothingEnabled = false;
    ctx.drawImage(image, Math.round(px - TILE_SIZE / 2), Math.round(py - TILE_SIZE / 2 + (player.seated ? 5 : 0)), TILE_SIZE, player.seated ? TILE_SIZE - 5 : TILE_SIZE);
  } else {
    ctx.fillStyle = isSelf ? "#f59e0b" : isBot ? "#a1a1aa" : "#10b981";
    ctx.beginPath();
    ctx.arc(px, py, TILE_SIZE * 0.35, 0, Math.PI * 2);
    ctx.fill();
  }

  ctx.fillStyle = "#f4f4f5";
  ctx.font = "11px sans-serif";
  ctx.textAlign = "center";
  ctx.fillText(player.username, px, py - TILE_SIZE * 0.55);
}

export function RoomCanvas({ token, room, user, onLeave }: Props) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const posRef = useRef({ x: 2, y: 2 });
  const visualPosRef = useRef<Map<number, { x: number; y: number }>>(new Map());
  const keysRef = useRef<Record<string, boolean>>({});
  const arcadeOpenRef = useRef(false);
  const playersRef = useRef<PlayerState[]>([]);
  const bubblesRef = useRef<Map<number, { text: string; expiresAt: number }>>(new Map());
  const tilesRef = useRef<TileItem[]>(parseLayout(room.layoutJson));
  const stompRef = useRef<Client | null>(null);
  const tabCycleRef = useRef<TabCycleState | null>(null);
  const isPaintingRef = useRef(false);
  const focusActiveRef = useRef(false);
  const onLeaveRef = useRef(onLeave);
  const tourRef = useRef<ReturnType<typeof driver> | null>(null);

  const [coords, setCoords] = useState({ x: 2, y: 2 });
  const [connected, setConnected] = useState(false);
  const [wsError, setWsError] = useState<string | null>(null);
  const [onlinePlayers, setOnlinePlayers] = useState<PlayerState[]>([]);
  const [feed, setFeed] = useState<FeedItem[]>([]);
  const [draft, setDraft] = useState("");

  // Focus Pod state
  const [manualFocus, setManualFocus] = useState(false);
  const [mutedInbox, setMutedInbox] = useState<FeedItem[]>([]);

  // Floor & personal desk editor state
  const [tiles, setTiles] = useState<TileItem[]>(() => parseLayout(room.layoutJson));
  const [templates, setTemplates] = useState<FloorTemplateResponse[]>([]);
  const [callerRole, setCallerRole] = useState<string>(room.callerRole || "MEMBER");
  const [members, setMembers] = useState<RoomMemberResponse[]>([]);
  const [editMode, setEditMode] = useState(false);
  const [focusedDesk, setFocusedDesk] = useState<TileItem | null>(null);
  const deskOpenRef = useRef(false);
  const [selectedBrush, setSelectedBrush] = useState<TileType | "ERASE">("WALL");
  const [brushMeta, setBrushMeta] = useState<string>("single_bed");
  const [editorError, setEditorError] = useState<string | null>(null);
  const [tableSaving, setTableSaving] = useState(false);
  const [tableError, setTableError] = useState<string | null>(null);
  const [tableChoice, setTableChoice] = useState<string>("");
  const [tableOpen, setTableOpen] = useState(false);
  const tableOpenRef = useRef(false);

  // Arcade & Friends state
  const [arcadeOpen, setArcadeOpen] = useState(false);
  const changeArcadeOpen = useCallback((open: boolean) => {
    if (arcadeOpenRef.current === open) return;
    arcadeOpenRef.current = open;
    keysRef.current = {};
    setArcadeOpen(open);
  }, []);
  const [leaderboards, setLeaderboards] = useState<Record<string, ArcadeScoreEntry[]>>({});
  const submitArcadeScore = useCallback((gameId: ArcadeGameId, score: number) => {
    if (stompRef.current?.connected) {
      stompRef.current.publish({
        destination: `/app/room.${room.id}.arcade.score`,
        body: JSON.stringify({ gameId, score }),
      });
    }
  }, [room.id]);
  const [friendsOpen, setFriendsOpen] = useState(false);
  const [friendEvents, setFriendEvents] = useState<FriendEvent[]>([]);

  const isGuest = user.role === "GUEST";
  const canEditFloor =
    !isGuest &&
    (callerRole === "OWNER" || callerRole === "HOST" || callerRole === "MANAGER");
  const isOwner = !isGuest && (callerRole === "OWNER" || callerRole === "HOST");
  const daylight = useRoomDaylight();
  const daylightRef = useRef(daylight);
  useEffect(() => {
    daylightRef.current = daylight;
  }, [daylight]);
  const changeTableOpen = useCallback((open: boolean) => {
    tableOpenRef.current = open;
    keysRef.current = {};
    setTableOpen(open);
  }, []);

  const assignedDesks = isGuest ? [] : tiles.filter(t =>
    t.type === "DESK" && t.meta?.trim().toLowerCase() === `desk:${user.username.toLowerCase()}`);
  const deskStillAssigned = focusedDesk && assignedDesks.some(d => d.x === focusedDesk.x && d.y === focusedDesk.y);
  const currentTile = tiles.find((t) => t.x === coords.x && t.y === coords.y);
  const cabinet = currentTile?.type === "ARCADE" ? currentTile.meta?.toUpperCase() ?? "REFLEX" : null;
  const arcadeTileGame = cabinet === "SNAKE" || cabinet === "TYPER" ? cabinet : cabinet === null ? null : "REFLEX";
  const isFocused = currentTile?.type === "FOCUS" || manualFocus;
  const nearbyTable = tiles.find(t => isTable(t) && Math.abs(t.x - coords.x) + Math.abs(t.y - coords.y) === 1) ?? null;
  const nearbyTableItems = nearbyTable ? tableItems(nearbyTable) : [];
  const tableAddOptions = TABLE_ITEMS.filter(item => !nearbyTableItems.some(placed => placed === item));
  const tableAddChoice = tableAddOptions.some(item => item === tableChoice) ? tableChoice : tableAddOptions[0] ?? "";
  const selfSeated = onlinePlayers.some(player => player.userId === user.id && player.seated);
  const nearbySeat = selfSeated ? null : tiles.find(t =>
    isSeat(t) && Math.abs(t.x - coords.x) + Math.abs(t.y - coords.y) === 1 &&
    !onlinePlayers.some(player => player.seated && player.x === t.x && player.y === t.y)) ?? null;
  const showTablePrompt = Boolean(nearbyTable) && !tableOpen && !focusedDesk && !editMode && !arcadeOpen;
  const showSeatPrompt = Boolean(selfSeated || nearbySeat) && !focusedDesk && !editMode && !arcadeOpen;
  const cameraTarget = focusedDesk ?? (tableOpen && !editMode ? nearbyTable : null);
  const cameraScale = focusedDesk ? 1.9 : 1.65;

  const startTour = useCallback(() => {
    tourRef.current?.destroy();
    const tour = driver({
      showProgress: true,
      popoverClass: "gamesaas-tour",
      onDestroyed: () => {
        localStorage.setItem("gamesaas_tour_seen", "1");
      },
      steps: [
        {
          element: "#tour-canvas",
          popover: {
            title: "Walk & Explore",
            description:
              "Use WASD or Arrow keys to move smoothly across the grid. Walk within 5 tiles of teammates (or OfficeBot) to chat.",
            side: "right",
            align: "start",
          },
        },
        {
          element: "#tour-focus",
          popover: {
            title: "Deep Work Focus Shield",
            description:
              "Step onto a POD tile or toggle Focus Shield to buffer proximity chat into a Focus Inbox—while urgent /w whispers still come straight through.",
            side: "bottom",
            align: "center",
          },
        },
        {
          element: "#tour-chat",
          popover: {
            title: "Proximity Chat & /w Whispers",
            description:
              "Messages here reach anyone inside your 5-tile ring. Type /w and press Tab to cycle online teammates for 1:1 whispers.",
            side: "left",
            align: "start",
          },
        },
        {
          element: canEditFloor ? "#tour-editor-btn" : "#tour-actions",
          popover: {
            title: "Customization & Multi-Game Arcade",
            description: canEditFloor
              ? "Click Edit Floor to drag-paint Walls, Desks, Furniture, Decor, Focus Pods, and Arcade cabinets. Step on a PLAY tile for Reflex, Snake, or Typer."
              : "Step onto an Arcade tile for Reflex, Snake, or Typer—or customize your assigned desk with personal decor.",
            side: "bottom",
            align: "end",
          },
        },
      ],
    });
    tourRef.current = tour;
    tour.drive();
  }, [canEditFloor]);

  useEffect(() => {
    if (localStorage.getItem("gamesaas_tour_seen")) return;
    const timer = window.setTimeout(() => startTour(), 450);
    return () => {
      window.clearTimeout(timer);
      tourRef.current?.destroy();
    };
  }, [startTour]);

  useEffect(() => {
    onLeaveRef.current = onLeave;
  }, [onLeave]);

  useEffect(() => {
    focusActiveRef.current = isFocused;
  }, [isFocused]);

  useEffect(() => {
    tilesRef.current = tiles;
  }, [tiles]);

  useEffect(() => {
    if (nearbyTable && !editMode) return;
    const timer = window.setTimeout(() => changeTableOpen(false), 0);
    return () => window.clearTimeout(timer);
  }, [nearbyTable, editMode, changeTableOpen]);

  const toggleSeat = useCallback(() => {
    const player = playersRef.current.find(p => p.userId === user.id);
    const { x, y } = posRef.current;
    const target = player?.seated
      ? [{ x, y: y + 1 }, { x: x - 1, y }, { x: x + 1, y }, { x, y: y - 1 }].find(p =>
        p.x >= 0 && p.y >= 0 && p.x < room.gridWidth && p.y < room.gridHeight &&
        !tilesRef.current.some(t => t.x === p.x && t.y === p.y && isSolidTile(t)))
      : tilesRef.current.find(t => isSeat(t) && Math.abs(t.x - x) + Math.abs(t.y - y) === 1 &&
        !playersRef.current.some(p => p.seated && p.x === t.x && p.y === t.y));
    if (target && stompRef.current?.connected) stompRef.current.publish({
      destination: `/app/room.${room.id}.seat`,
      body: JSON.stringify({ x: target.x, y: target.y, sit: !player?.seated }),
    });
  }, [room.id, room.gridWidth, room.gridHeight, user.id]);

  const toggleTable = useCallback(() => {
    const { x, y } = posRef.current;
    if (!tilesRef.current.some(t => isTable(t) && Math.abs(t.x - x) + Math.abs(t.y - y) === 1)) return;
    changeTableOpen(!tableOpenRef.current);
  }, [changeTableOpen]);

  useEffect(() => {
    if (!arcadeTileGame) changeArcadeOpen(false);
  }, [arcadeTileGame, changeArcadeOpen]);

  useEffect(() => {
    if (isGuest) return;
    apiRequest<RoomMemberResponse[]>(`/rooms/${room.id}/members`, { token })
      .then((list) => {
        setMembers(list);
        const me = list.find((m) => m.userId === user.id);
        if (me) setCallerRole(me.role);
      })
      .catch(() => {});
  }, [room.id, token, user.id, isGuest]);

  useEffect(() => {
    if (!editMode || !canEditFloor || templates.length > 0) return;
    apiRequest<FloorTemplateResponse[]>("/rooms/templates", { token })
      .then(setTemplates)
      .catch(() => {});
  }, [editMode, canEditFloor, templates.length, token]);

  useEffect(() => {
    const client = new Client({
      brokerURL: WS_URL,
      connectHeaders: {
        Authorization: `Bearer ${token}`,
      },
      reconnectDelay: 3000,
      onConnect: () => {
        setConnected(true);
        setWsError(null);

        client.subscribe(`/topic/room.${room.id}`, (frame) => {
          const event: RoomEvent = JSON.parse(frame.body);
          if (event.type === "CLOSED") {
            onLeaveRef.current();
            return;
          }
          playersRef.current = event.players;
          if (event.actor?.userId === user.id && event.type !== "LEFT") {
            const { x, y } = event.actor;
            posRef.current = { x, y };
            setCoords({ x, y });
          }
          setOnlinePlayers(event.players);
        });

        client.subscribe(`/topic/room.${room.id}.chat`, (frame) => {
          const msg: ChatEvent = JSON.parse(frame.body);
          const dist = Math.hypot(
            msg.x - posRef.current.x,
            msg.y - posRef.current.y
          );
          if (dist > PROXIMITY_RADIUS) return;

          const entry: FeedItem = {
            id: `${msg.timestamp}-${msg.senderId}`,
            kind: "proximity",
            label: msg.senderUsername,
            text: msg.content,
          };

          if (focusActiveRef.current && msg.senderId !== user.id) {
            setMutedInbox((prev) => [...prev.slice(-29), entry]);
            return;
          }

          bubblesRef.current.set(msg.senderId, {
            text: msg.content,
            expiresAt: Date.now() + BUBBLE_TTL_MS,
          });
          setFeed((prev) => [...prev.slice(-49), entry]);
        });

        client.subscribe("/user/queue/whispers", (frame) => {
          const w: WhisperEvent = JSON.parse(frame.body);
          const direction =
            w.fromUsername === user.username
              ? `to ${w.toUsername}`
              : `from ${w.fromUsername}`;
          setFeed((prev) => [
            ...prev.slice(-49),
            {
              id: `${w.timestamp}-${w.fromUsername}-${w.toUsername}`,
              kind: "whisper",
              label: `[Whisper ${direction}]`,
              text: w.content,
            },
          ]);
        });

        if (!isGuest) {
          client.subscribe("/user/queue/friends", (frame) => {
            const ev: FriendEvent = JSON.parse(frame.body);
            setFriendEvents((prev) => [...prev.slice(-29), ev]);
          });
        }

        client.subscribe(`/topic/room.${room.id}.layout`, (frame) => {
          const event: LayoutEvent = JSON.parse(frame.body);
          const nextTiles = parseLayout(event.layoutJson);
          setTiles(nextTiles);
          setFeed((prev) => [
            ...prev.slice(-49),
            {
              id: `${Date.now()}-layout`,
              kind: "system",
              label: "[Floor Plan]",
              text: `Updated by ${event.updatedBy}`,
            },
          ]);
        });

        client.subscribe(`/topic/room.${room.id}.members`, (frame) => {
          const updated: RoomMemberResponse[] = JSON.parse(frame.body);
          setMembers(updated);
          const me = updated.find((m) => m.userId === user.id);
          if (me) setCallerRole(me.role);
        });

        client.subscribe(`/topic/room.${room.id}.arcade`, (frame) => {
          const event: ArcadeEvent = JSON.parse(frame.body);
          setLeaderboards((prev) => ({
            ...prev,
            [event.gameId || "REFLEX"]: event.leaderboard,
          }));
        });

        client.publish({
          destination: `/app/room.${room.id}.join`,
          body: "{}",
        });
      },
      onDisconnect: () => setConnected(false),
      onWebSocketClose: () => setConnected(false),
      onWebSocketError: () => setWsError("WebSocket connection error — retrying..."),
      onStompError: (frame) =>
        setWsError(frame.headers["message"] || "STOMP broker error"),
    });

    client.activate();
    stompRef.current = client;

    return () => {
      client.deactivate();
      stompRef.current = null;
    };
  }, [room.id, token, user.id, user.username, isGuest]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const active = document.activeElement as HTMLElement | null;
      const typing = active?.tagName === "INPUT" || active?.tagName === "TEXTAREA" ||
        active?.tagName === "SELECT" || active?.isContentEditable;
      // Held arcade keys must be released and pressed again to walk after closing.
      if (arcadeOpenRef.current || deskOpenRef.current || e.repeat || typing) return;
      if (e.key.toLowerCase() === "e") {
        toggleSeat();
        return;
      }
      if (e.key.toLowerCase() === "q") {
        toggleTable();
        return;
      }
      keysRef.current[e.key.toLowerCase()] = true;
    };
    const onKeyUp = (e: KeyboardEvent) => {
      keysRef.current[e.key.toLowerCase()] = false;
    };
    window.addEventListener("keydown", onKeyDown);
    window.addEventListener("keyup", onKeyUp);

    let animId: number;
    let lastMove = 0;
    const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)");

    const render = (time: number) => {
      if (!arcadeOpenRef.current && !deskOpenRef.current && !tableOpenRef.current && stompRef.current?.connected &&
          playersRef.current.some(player => player.userId === user.id) && time - lastMove > STEP_COOLDOWN_MS) {
        let { x, y } = posRef.current;
        const k = keysRef.current;
        if (k["w"] || k["arrowup"]) y -= 1;
        else if (k["s"] || k["arrowdown"]) y += 1;
        else if (k["a"] || k["arrowleft"]) x -= 1;
        else if (k["d"] || k["arrowright"]) x += 1;

        x = Math.max(0, Math.min(room.gridWidth - 1, x));
        y = Math.max(0, Math.min(room.gridHeight - 1, y));

        const isSolid = tilesRef.current.some(
          (t) =>
            t.x === x &&
            t.y === y &&
            isSolidTile(t)
        );

        if (!isSolid && (x !== posRef.current.x || y !== posRef.current.y)) {
          lastMove = time;

          if (stompRef.current?.connected) {
            stompRef.current.publish({
              destination: `/app/room.${room.id}.move`,
              body: JSON.stringify({ x, y }),
            });
          }
        }
      }

      const canvas = canvasRef.current;
      const ctx = canvas?.getContext("2d");
      if (canvas && ctx) {
        ctx.clearRect(0, 0, canvas.width, canvas.height);

        const hasFloor = drawRoomFloor(ctx, TILE_SIZE);
        ctx.strokeStyle = hasFloor ? "rgba(12, 14, 17, .22)" : "#171b22";
        ctx.lineWidth = 1;
        for (let gx = 0; gx <= room.gridWidth; gx++) {
          ctx.beginPath();
          ctx.moveTo(gx * TILE_SIZE, 0);
          ctx.lineTo(gx * TILE_SIZE, canvas.height);
          ctx.stroke();
        }
        for (let gy = 0; gy <= room.gridHeight; gy++) {
          ctx.beginPath();
          ctx.moveTo(0, gy * TILE_SIZE);
          ctx.lineTo(canvas.width, gy * TILE_SIZE);
          ctx.stroke();
        }

        for (const tile of tilesRef.current) {
          drawTile(ctx, tile, daylightRef.current, reducedMotion.matches ? 0 : time);
        }

        const activePlayers =
          playersRef.current.length > 0
            ? playersRef.current
            : [{ userId: user.id, username: user.username, x: posRef.current.x, y: posRef.current.y, avatarStyle: user.avatarStyle }];

        const activeIds = new Set(activePlayers.map((p) => p.userId));
        for (const cachedId of visualPosRef.current.keys()) {
          if (!activeIds.has(cachedId)) visualPosRef.current.delete(cachedId);
        }

        const selfVis = visualPosRef.current.get(user.id) ?? posRef.current;
        const selfPx = selfVis.x * TILE_SIZE + TILE_SIZE / 2;
        const selfPy = selfVis.y * TILE_SIZE + TILE_SIZE / 2;
        ctx.strokeStyle = focusActiveRef.current
          ? "rgba(56, 189, 248, 0.06)"
          : "rgba(217, 119, 6, 0.16)";
        ctx.beginPath();
        ctx.arc(selfPx, selfPy, PROXIMITY_RADIUS * TILE_SIZE, 0, Math.PI * 2);
        ctx.stroke();

        const now = Date.now();
        for (const p of activePlayers) {
          const targetX = p.userId === user.id ? posRef.current.x : p.x;
          const targetY = p.userId === user.id ? posRef.current.y : p.y;
          const curr = visualPosRef.current.get(p.userId) ?? { x: targetX, y: targetY };
          const nextVis = {
            x: Math.abs(targetX - curr.x) < 0.01 ? targetX : curr.x + (targetX - curr.x) * 0.28,
            y: Math.abs(targetY - curr.y) < 0.01 ? targetY : curr.y + (targetY - curr.y) * 0.28,
          };
          visualPosRef.current.set(p.userId, nextVis);

          const isSelf = p.userId === user.id;
          const onPod = tilesRef.current.some(
            (t) => t.x === targetX && t.y === targetY && t.type === "FOCUS"
          );
          drawAvatar(
            ctx,
            p,
            nextVis.x,
            nextVis.y,
            isSelf,
            onPod || (isSelf && focusActiveRef.current)
          );

          const bubble = bubblesRef.current.get(p.userId);
          if (bubble && bubble.expiresAt > now) {
            const px = nextVis.x * TILE_SIZE + TILE_SIZE / 2;
            const py = nextVis.y * TILE_SIZE + TILE_SIZE / 2;
            const label = bubble.text.slice(0, 28);
            const width = Math.max(44, label.length * 6.5 + 14);
            const bx = Math.max(4, Math.min(canvas.width - width - 4, px - width / 2));
            const by = Math.max(4, py - TILE_SIZE * 1.35);

            ctx.fillStyle = "rgba(19, 22, 27, 0.94)";
            ctx.strokeStyle = "#d97706";
            ctx.fillRect(bx, by, width, 20);
            ctx.strokeRect(bx, by, width, 20);

            ctx.fillStyle = "#f4f4f5";
            ctx.font = "11px sans-serif";
            ctx.textAlign = "center";
            ctx.fillText(label, bx + width / 2, by + 13);
          }
        }
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => {
      cancelAnimationFrame(animId);
      window.removeEventListener("keydown", onKeyDown);
      window.removeEventListener("keyup", onKeyUp);
    };
  }, [room, user.id, user.username, user.avatarStyle, toggleSeat, toggleTable]);

  function paintTileAtEvent(e: MouseEvent<HTMLCanvasElement>) {
    if (!editMode || !canEditFloor || deskOpenRef.current) return;

    const canvas = e.currentTarget;
    const rect = canvas.getBoundingClientRect();
    const scaleX = canvas.width / rect.width;
    const scaleY = canvas.height / rect.height;
    const gx = Math.floor(((e.clientX - rect.left) * scaleX) / TILE_SIZE);
    const gy = Math.floor(((e.clientY - rect.top) * scaleY) / TILE_SIZE);
    if (gx < 0 || gx >= room.gridWidth || gy < 0 || gy >= room.gridHeight) return;

    const metaNeeded =
      selectedBrush === "FURNITURE" ||
      selectedBrush === "DECOR" ||
      selectedBrush === "ARCADE" ||
      (selectedBrush === "DESK" && brushMeta.startsWith("desk:"));
    const metaVal = metaNeeded ? brushMeta.trim() || undefined : undefined;

    setTiles((prev) => {
      const existing = prev.find((t) => t.x === gx && t.y === gy);
      if (selectedBrush === "ERASE") {
        return existing ? prev.filter((t) => !(t.x === gx && t.y === gy)) : prev;
      }
      if (existing && existing.type === selectedBrush && existing.meta === metaVal) {
        return prev;
      }
      const filtered = prev.filter((t) => !(t.x === gx && t.y === gy));
      return [...filtered, { x: gx, y: gy, type: selectedBrush, meta: metaVal }];
    });
  }

  function sitAtSeat(event: MouseEvent<HTMLCanvasElement>) {
    if (editMode || arcadeOpenRef.current || deskOpenRef.current || !stompRef.current?.connected) return;
    const canvas = event.currentTarget;
    const rect = canvas.getBoundingClientRect();
    const x = Math.floor((event.clientX - rect.left) * canvas.width / rect.width / TILE_SIZE);
    const y = Math.floor((event.clientY - rect.top) * canvas.height / rect.height / TILE_SIZE);
    if (Math.abs(x - coords.x) + Math.abs(y - coords.y) !== 1 || !tiles.some(t => t.x === x && t.y === y && isSeat(t))) return;
    stompRef.current.publish({ destination: `/app/room.${room.id}.seat`, body: JSON.stringify({ x, y, sit: true }) });
  }

  function openDesk() {
    const nearest = assignedDesks.reduce<TileItem | null>((best, desk) => {
      const distance = (tile: TileItem) => Math.hypot(tile.x - coords.x, tile.y - coords.y);
      return !best || distance(desk) < distance(best) ? desk : best;
    }, null);
    if (!nearest) return;
    deskOpenRef.current = true;
    keysRef.current = {};
    changeArcadeOpen(false);
    setFocusedDesk(nearest);
  }

  function closeDesk() {
    deskOpenRef.current = false;
    keysRef.current = {};
    setFocusedDesk(null);
  }

  async function saveTableItems(items: string[]) {
    if (!nearbyTable || tableSaving) return;
    setTableSaving(true);
    setTableError(null);
    try {
      const updated = await apiRequest<RoomResponse>(`/rooms/${room.id}/tables/${nearbyTable.x}/${nearbyTable.y}`, {
        method: "PUT",
        body: { items },
        token,
      });
      setTiles(parseLayout(updated.layoutJson));
    } catch (err) {
      setTableError(err instanceof Error ? err.message : "Could not update this table");
    } finally {
      setTableSaving(false);
    }
  }

  async function handleSaveLayout() {
    setEditorError(null);
    try {
      await apiRequest(`/rooms/${room.id}/layout`, {
        method: "PUT",
        body: { tiles },
        token,
      });
      setEditMode(false);
    } catch (err) {
      setEditorError(err instanceof Error ? err.message : "Failed to save layout");
    }
  }

  async function handleToggleManager(target: RoomMemberResponse) {
    const nextRole = target.role === "MANAGER" ? "MEMBER" : "MANAGER";
    try {
      await apiRequest(`/rooms/${room.id}/members/${target.userId}/role`, {
        method: "PATCH",
        body: { role: nextRole },
        token,
      });
      setMembers((prev) =>
        prev.map((m) => (m.userId === target.userId ? { ...m, role: nextRole } : m))
      );
    } catch (err) {
      setEditorError(err instanceof Error ? err.message : "Failed to update role");
    }
  }

  async function handlePermanentLeaveOrDelete() {
    const confirmed = window.confirm(
      isOwner
        ? `Permanently delete "${room.name}" for all members?`
        : `Leave "${room.name}" permanently? You will need the invite code to rejoin.`
    );
    if (!confirmed) return;

    setEditorError(null);
    try {
      await apiRequest<void>(
        isOwner ? `/rooms/${room.id}` : `/rooms/${room.id}/members/me`,
        { method: "DELETE", token }
      );
      onLeave();
    } catch (err) {
      setEditorError(err instanceof Error ? err.message : "Action failed");
    }
  }

  function flushMutedInbox() {
    if (mutedInbox.length === 0) return;
    setFeed((prev) => [...prev.slice(-40), ...mutedInbox]);
    setMutedInbox([]);
  }

  function handleDraftKeyDown(e: ReactKeyboardEvent<HTMLInputElement>) {
    if (e.key !== "Tab") return;

    const activeCycle = tabCycleRef.current;
    if (activeCycle && draft === activeCycle.lastApplied) {
      e.preventDefault();
      const step = e.shiftKey ? -1 : 1;
      const nextIndex =
        (activeCycle.index + step + activeCycle.candidates.length) %
        activeCycle.candidates.length;
      const nextDraft = `/w ${activeCycle.candidates[nextIndex]} `;
      tabCycleRef.current = {
        ...activeCycle,
        index: nextIndex,
        lastApplied: nextDraft,
      };
      setDraft(nextDraft);
      return;
    }

    const match = draft.match(/^\/w(?:\s+(\S*))?$/i);
    if (!match) return;

    const prefix = (match[1] ?? "").toLowerCase();
    const candidates = onlinePlayers
      .map((p) => p.username)
      .filter(
        (name) =>
          name !== user.username &&
          name !== "OfficeBot" &&
          name.toLowerCase().startsWith(prefix)
      );

    if (candidates.length === 0) return;

    e.preventDefault();
    const firstDraft = `/w ${candidates[0]} `;
    tabCycleRef.current = {
      candidates,
      index: 0,
      lastApplied: firstDraft,
    };
    setDraft(firstDraft);
  }

  function handleSendChat(e: FormEvent) {
    e.preventDefault();
    tabCycleRef.current = null;
    const trimmed = draft.trim();
    if (!trimmed || !stompRef.current?.connected) return;

    if (trimmed.startsWith("/w ")) {
      const parts = trimmed.slice(3).trim().split(/\s+/);
      const targetUsername = parts[0];
      const content = trimmed.slice(3).trim().slice(targetUsername.length).trim();
      if (targetUsername && content) {
        stompRef.current.publish({
          destination: `/app/room.${room.id}.whisper`,
          body: JSON.stringify({ targetUsername, content }),
        });
      }
    } else {
      stompRef.current.publish({
        destination: `/app/room.${room.id}.chat`,
        body: JSON.stringify({ content: trimmed }),
      });
    }
    setDraft("");
  }

  const otherOnlineNames = onlinePlayers
    .map((p) => p.username)
    .filter((name) => name !== user.username && name !== "OfficeBot");

  return (
    <div className="card">
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div className="row" style={{ gap: "0.45rem" }}>
          <span
            style={{
              width: 8,
              height: 8,
              borderRadius: "50%",
              background: connected ? "#10b981" : "#71717a",
              display: "inline-block",
            }}
          />
          <strong>{room.name}</strong>
          <span className="muted mono" style={{ fontSize: "0.78rem" }}>
            {room.code ? `• ${room.code} ` : ""}• {callerRole} • {onlinePlayers.length} online • (
            {coords.x},{coords.y})
          </span>
        </div>
        <div id="tour-actions" className="row">
          <button
            id="tour-focus"
            type="button"
            className={isFocused ? "" : "secondary"}
            onClick={() => setManualFocus((v) => !v)}
          >
            {isFocused ? "Focus Shield ON" : "Focus Shield"}
          </button>
          {arcadeTileGame && (
            <button onClick={() => changeArcadeOpen(!arcadeOpenRef.current)}>
              {arcadeOpen ? "Close Arcade" : `Play ${arcadeTileGame}`}
            </button>
          )}
          {canEditFloor && (
            <button
              id="tour-editor-btn"
              className="secondary"
              onClick={() => setEditMode((v) => !v)}
            >
              {editMode ? "Exit Editor" : "Edit Floor"}
            </button>
          )}
          {!editMode && assignedDesks.length > 0 && (
            <button type="button" className="secondary" onClick={openDesk}>Decorate Desk</button>
          )}
          {!isGuest && (
            <button
              type="button"
              className={friendsOpen ? "" : "secondary"}
              onClick={() => setFriendsOpen((v) => !v)}
            >
              Friends
            </button>
          )}
          <button
            type="button"
            className="secondary"
            onClick={startTour}
            title="Replay guided tour"
          >
            ? Tour
          </button>
          <button className="secondary" onClick={onLeave}>
            {isGuest ? "Exit Demo" : "Lobby"}
          </button>
          {!isGuest && (
            <button
              type="button"
              className="secondary"
              style={{ color: "#f87171" }}
              onClick={handlePermanentLeaveOrDelete}
            >
              {isOwner ? "Delete" : "Leave"}
            </button>
          )}
        </div>
      </div>

      {wsError && <p className="error">{wsError}</p>}

      {friendsOpen && !isGuest && (
        <FriendsDrawer
          token={token}
          currentRoomId={room.id}
          currentCoords={coords}
          events={friendEvents}
          onSendFriendChat={(toUsername, content) => {
            stompRef.current?.publish({
              destination: "/app/friends.chat",
              body: JSON.stringify({ toUsername, content }),
            });
          }}
          onSendGift={(toUsername, itemKey, message) => {
            stompRef.current?.publish({
              destination: "/app/friends.gift",
              body: JSON.stringify({ toUsername, itemKey, message }),
            });
          }}
        />
      )}

      {editMode && canEditFloor && (
        <div
          className="row"
          style={{
            background: "#0b0d11",
            padding: "0.6rem 0.75rem",
            borderRadius: "6px",
            border: "1px solid rgba(255,255,255,0.1)",
            justifyContent: "space-between",
          }}
        >
          <div className="row">
            <span className="muted">Brush:</span>
            {(["WALL", "DESK", "FURNITURE", "DECOR", "ARCADE", "FOCUS", "ERASE"] as const).map((b) => (
              <button
                key={b}
                type="button"
                className={selectedBrush === b ? "" : "secondary"}
                onClick={() => {
                  setSelectedBrush(b);
                  if (b === "FURNITURE") setBrushMeta("single_bed");
                  else if (b === "DECOR") setBrushMeta("persian_rug");
                  else if (b === "ARCADE") setBrushMeta("REFLEX");
                  else if (b === "DESK") setBrushMeta("");
                }}
              >
                {b}
              </button>
            ))}

            {selectedBrush === "FURNITURE" && (
              <select value={brushMeta} onChange={(e) => setBrushMeta(e.target.value)}>
                {FURNITURE_ITEMS.map((item) => (
                  <option key={item} value={item}>
                    {item}
                  </option>
                ))}
              </select>
            )}

            {selectedBrush === "DECOR" && (
              <select value={brushMeta} onChange={(e) => setBrushMeta(e.target.value)}>
                {DECOR_ITEMS.map((item) => (
                  <option key={item} value={item}>
                    {item}
                  </option>
                ))}
              </select>
            )}

            {selectedBrush === "ARCADE" && (
              <select value={brushMeta} onChange={(e) => setBrushMeta(e.target.value)}>
                <option value="REFLEX">REFLEX</option>
                <option value="SNAKE">SNAKE</option>
                <option value="TYPER">TYPER</option>
              </select>
            )}

            {selectedBrush === "DESK" && editMode && (
              <select value={brushMeta} onChange={(e) => setBrushMeta(e.target.value)}>
                <option value="">Unassigned Desk</option>
                {members.map((m) => (
                  <option key={m.userId} value={`desk:${m.username}`}>
                    Assign: {m.username}
                  </option>
                ))}
              </select>
            )}

            {editMode && templates.length > 0 && (
              <select
                defaultValue=""
                onChange={(e) => {
                  const found = templates.find((t) => t.id === e.target.value);
                  if (found) setTiles(found.tiles);
                }}
              >
                <option value="" disabled>
                  Load Preset...
                </option>
                {templates.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.label}
                  </option>
                ))}
              </select>
            )}
          </div>
          {editMode && (
            <button type="button" onClick={handleSaveLayout}>
              Save & Broadcast Layout
            </button>
          )}
        </div>
      )}

      {editorError && <p className="error">{editorError}</p>}

      <div className="row" style={{ alignItems: "flex-start" }}>
        <div id="tour-canvas" style={{ position: "relative", flex: "1 1 600px", minWidth: 0 }}>
          <div className="desk-camera">
          <canvas
            ref={canvasRef}
            onClick={sitAtSeat}
            onMouseDown={(e) => {
              isPaintingRef.current = true;
              paintTileAtEvent(e);
            }}
            onMouseMove={(e) => {
              if (isPaintingRef.current) paintTileAtEvent(e);
            }}
            onMouseUp={() => {
              isPaintingRef.current = false;
            }}
            onMouseLeave={() => {
              isPaintingRef.current = false;
            }}
            style={{
              cursor: editMode ? "crosshair" : "default",
              transformOrigin: cameraTarget ? `${(cameraTarget.x + .5) / room.gridWidth * 100}% ${(cameraTarget.y + .5) / room.gridHeight * 100}%` : undefined,
              transform: cameraTarget ? `translate(${50 - (cameraTarget.x + .5) / room.gridWidth * 100}%, ${50 - (cameraTarget.y + .5) / room.gridHeight * 100}%) scale(${cameraScale})` : undefined,
            }}
            width={room.gridWidth * TILE_SIZE}
            height={room.gridHeight * TILE_SIZE}
          />
          </div>

          {(showTablePrompt || showSeatPrompt) && (
            <div className="room-action-stack" aria-live="polite">
              {showTablePrompt && (
                <button type="button" className="room-action-button" onClick={toggleTable}>
                  <span className="room-action-key">Q</span>
                  <span>Edit table</span>
                </button>
              )}
              {showSeatPrompt && (
                <button type="button" className="room-action-button" onClick={toggleSeat}>
                  <span className="room-action-key">E</span>
                  <span>{selfSeated ? "Stand" : "Sit"}</span>
                </button>
              )}
            </div>
          )}

          {tableOpen && nearbyTable && !focusedDesk && !editMode && !arcadeOpen && (
            <section className="room-table-panel" aria-label="Table controls">
              <div className="row room-table-header">
                <strong>Hub table</strong>
                <button type="button" className="secondary" onClick={() => changeTableOpen(false)}>Close (Q)</button>
              </div>
              <div className="row">
                <select
                  aria-label="Table item"
                  value={tableAddChoice}
                  disabled={tableSaving || tableAddOptions.length === 0}
                  onChange={event => setTableChoice(event.target.value)}
                >
                  {tableAddOptions.length === 0
                    ? <option value="">All items placed</option>
                    : tableAddOptions.map(item => <option key={item} value={item}>{item.replaceAll("_", " ")}</option>)}
                </select>
                <button
                  type="button"
                  disabled={tableSaving || !tableAddChoice}
                  onClick={() => {
                    void saveTableItems([...nearbyTableItems, tableAddChoice]);
                    setTableChoice("");
                  }}
                >
                  Add to table
                </button>
              </div>
              <div className="room-table-items">
                {nearbyTableItems.length === 0
                  ? <span className="muted">Table is clear.</span>
                  : nearbyTableItems.map(item => (
                    <button
                      key={item}
                      type="button"
                      className="secondary"
                      disabled={tableSaving}
                      onClick={() => void saveTableItems(nearbyTableItems.filter(placed => placed !== item))}
                    >
                      Remove {item.replaceAll("_", " ")}
                    </button>
                  ))}
              </div>
              {tableError && <p className="error" role="alert">{tableError}</p>}
            </section>
          )}

          {focusedDesk && <DeskCustomizer desk={focusedDesk} tiles={tiles} width={room.gridWidth}
            height={room.gridHeight} items={DECOR_ITEMS} onClose={closeDesk} onApply={async tile => {
              if (!deskStillAssigned) throw new Error("This desk is no longer assigned to you.");
              const updated = await apiRequest<RoomResponse>(`/rooms/${room.id}/tiles/personal`, {
                method: "PUT", body: { tiles: [tile] }, token,
              });
              setTiles(parseLayout(updated.layoutJson));
            }} />}

          {arcadeOpen && arcadeTileGame && (
            <ArcadeModal
              key={arcadeTileGame}
              initialGame={arcadeTileGame}
              leaderboards={leaderboards}
              onSubmitScore={submitArcadeScore}
              onClose={() => changeArcadeOpen(false)}
            />
          )}
        </div>

        <div
          id="tour-chat"
          style={{
            flex: "1 1 260px",
            minWidth: "240px",
            height: `${Math.min(room.gridHeight * TILE_SIZE, 540)}px`,
            display: "flex",
            flexDirection: "column",
            background: "#0b0d11",
            border: "1px solid rgba(255, 255, 255, 0.1)",
            borderRadius: "6px",
            padding: "0.75rem",
            gap: "0.5rem",
          }}
        >
          <div className="muted" style={{ fontSize: "0.75rem" }}>
            Online: {onlinePlayers.map((p) => p.username).join(", ") || user.username}
          </div>

          {mutedInbox.length > 0 && (
            <button
              type="button"
              className="secondary"
              style={{ fontSize: "0.75rem", padding: "0.3rem 0.5rem", color: "#bae6fd" }}
              onClick={flushMutedInbox}
            >
              {mutedInbox.length} message(s) buffered while focused — Show
            </button>
          )}

          {isOwner && members.length > 1 && (
            <div
              style={{
                borderBottom: "1px solid rgba(255,255,255,0.08)",
                paddingBottom: "0.4rem",
                fontSize: "0.75rem",
              }}
            >
              <span className="muted">Permissions: </span>
              {members
                .filter((m) => m.userId !== user.id)
                .map((m) => (
                  <button
                    key={m.userId}
                    type="button"
                    className="secondary"
                    style={{
                      padding: "0.15rem 0.45rem",
                      fontSize: "0.72rem",
                      marginRight: "0.35rem",
                    }}
                    onClick={() => handleToggleManager(m)}
                  >
                    {m.username} ({m.role})
                  </button>
                ))}
            </div>
          )}

          <div
            style={{
              flex: 1,
              overflowY: "auto",
              display: "flex",
              flexDirection: "column",
              gap: "0.35rem",
              fontSize: "0.85rem",
            }}
          >
            {feed.length === 0 && (
              <span className="muted">
                Walk within 5 tiles to chat, step on a POD tile to focus, or type{" "}
                <code>/w</code> + <code>Tab</code> to whisper.
              </span>
            )}
            {feed.map((item) => (
              <div
                key={item.id}
                style={{
                  color:
                    item.kind === "whisper"
                      ? "#f59e0b"
                      : item.kind === "system"
                      ? "#94a3b8"
                      : "#e4e4e7",
                }}
              >
                <strong>{item.label}:</strong> {item.text}
              </div>
            ))}
          </div>

          {draft.toLowerCase().startsWith("/w") && (
            <div className="muted" style={{ fontSize: "0.72rem" }}>
              {otherOnlineNames.length > 0
                ? `Tab to cycle: ${otherOnlineNames.join(", ")}`
                : "No other players online to whisper."}
            </div>
          )}

          <form className="row" onSubmit={handleSendChat}>
            <input
              placeholder="Say nearby or /w + Tab"
              value={draft}
              onKeyDown={handleDraftKeyDown}
              onChange={(e) => {
                tabCycleRef.current = null;
                setDraft(e.target.value);
              }}
            />
            <button type="submit">Send</button>
          </form>
        </div>
      </div>
    </div>
  );
}
