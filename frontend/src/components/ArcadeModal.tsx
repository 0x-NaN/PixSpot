import { useEffect, useEffectEvent, useRef, useState } from "react";
import type { ArcadeScoreEntry } from "../types";

export type ArcadeGameId = "REFLEX" | "SNAKE" | "TYPER";

interface Props {
  initialGame: ArcadeGameId;
  leaderboards: Record<string, ArcadeScoreEntry[]>;
  onSubmitScore: (gameId: ArcadeGameId, score: number) => void;
  onClose: () => void;
}

const TARGETS = 5;
const SNAKE_GRID = 16;
const SNAKE_CELL = 16;
const TYPER_SECONDS = 15;
const TYPER_PROMPTS = [
  "git commit -m 'ship spatial hangout'",
  "docker exec gamesaas-redis redis-cli ping",
  "kubectl get pods -n production --watch",
  "stomp.publish('/app/room.1.move', pos)",
  "select count(*) from friendships where status='ACCEPTED'",
];

export function ArcadeModal({
  initialGame,
  leaderboards,
  onSubmitScore,
  onClose,
}: Props) {
  const [gameId, setGameId] = useState<ArcadeGameId>(initialGame);

  // REFLEX state
  const [reflexActive, setReflexActive] = useState(false);
  const [hitsLeft, setHitsLeft] = useState(TARGETS);
  const [targetPos, setTargetPos] = useState({ top: 40, left: 40 });
  const [reflexStart, setReflexStart] = useState(0);
  const [reflexResult, setReflexResult] = useState<number | null>(null);

  // SNAKE state
  const snakeCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const snakeDirRef = useRef({ dx: 1, dy: 0 });
  const [snakeActive, setSnakeActive] = useState(false);
  const [snakeScore, setSnakeScore] = useState<number | null>(null);

  // TYPER state
  const [typerActive, setTyperActive] = useState(false);
  const [typerPrompt, setTyperPrompt] = useState(TYPER_PROMPTS[0]);
  const [typerInput, setTyperInput] = useState("");
  const [typerTimeLeft, setTyperTimeLeft] = useState(TYPER_SECONDS);
  const [typerWpm, setTyperWpm] = useState<number | null>(null);
  const [typerTypedChars, setTyperTypedChars] = useState(0);

  const finishTyper = useEffectEvent(() => {
    const wpm = Math.max(1, Math.round((typerTypedChars / 5) * (60 / TYPER_SECONDS)));
    setTyperActive(false);
    setTyperWpm(wpm);
    onSubmitScore("TYPER", wpm);
  });

  // SNAKE loop
  useEffect(() => {
    if (!snakeActive || gameId !== "SNAKE") return;

    let snake = [
      { x: 6, y: 8 },
      { x: 5, y: 8 },
      { x: 4, y: 8 },
    ];
    snakeDirRef.current = { dx: 1, dy: 0 };
    let food = { x: 11, y: 8 };
    let score = 0;

    const onKey = (e: KeyboardEvent) => {
      const k = e.key.toLowerCase();
      const d = snakeDirRef.current;
      if ((k === "arrowup" || k === "w") && d.dy === 0) snakeDirRef.current = { dx: 0, dy: -1 };
      else if ((k === "arrowdown" || k === "s") && d.dy === 0) snakeDirRef.current = { dx: 0, dy: 1 };
      else if ((k === "arrowleft" || k === "a") && d.dx === 0) snakeDirRef.current = { dx: -1, dy: 0 };
      else if ((k === "arrowright" || k === "d") && d.dx === 0) snakeDirRef.current = { dx: 1, dy: 0 };
    };
    window.addEventListener("keydown", onKey);

    const tick = window.setInterval(() => {
      const head = {
        x: snake[0].x + snakeDirRef.current.dx,
        y: snake[0].y + snakeDirRef.current.dy,
      };

      if (
        head.x < 0 ||
        head.x >= SNAKE_GRID ||
        head.y < 0 ||
        head.y >= SNAKE_GRID ||
        snake.some((s) => s.x === head.x && s.y === head.y)
      ) {
        setSnakeActive(false);
        setSnakeScore(score);
        if (score > 0) onSubmitScore("SNAKE", score);
        return;
      }

      const ate = head.x === food.x && head.y === food.y;
      snake = ate ? [head, ...snake] : [head, ...snake.slice(0, -1)];
      if (ate) {
        score += 1;
        setSnakeScore(score);
        food = {
          x: Math.floor(Math.random() * SNAKE_GRID),
          y: Math.floor(Math.random() * SNAKE_GRID),
        };
      }

      const ctx = snakeCanvasRef.current?.getContext("2d");
      if (ctx) {
        ctx.clearRect(0, 0, SNAKE_GRID * SNAKE_CELL, SNAKE_GRID * SNAKE_CELL);
        ctx.fillStyle = "#10b981";
        for (const seg of snake) {
          ctx.fillRect(seg.x * SNAKE_CELL + 1, seg.y * SNAKE_CELL + 1, SNAKE_CELL - 2, SNAKE_CELL - 2);
        }
        ctx.fillStyle = "#f59e0b";
        ctx.fillRect(food.x * SNAKE_CELL + 2, food.y * SNAKE_CELL + 2, SNAKE_CELL - 4, SNAKE_CELL - 4);
      }
    }, 125);

    return () => {
      window.removeEventListener("keydown", onKey);
      window.clearInterval(tick);
    };
  }, [snakeActive, gameId, onSubmitScore]);

  // TYPER countdown
  useEffect(() => {
    if (!typerActive || gameId !== "TYPER") return;
    const t = window.setTimeout(() => {
      setTyperTimeLeft(typerTimeLeft - 1);
      if (typerTimeLeft === 1) finishTyper();
    }, 1000);
    return () => window.clearTimeout(t);
  }, [typerActive, typerTimeLeft, gameId]);

  function startReflex() {
    setHitsLeft(TARGETS);
    setReflexResult(null);
    setTargetPos({
      top: 15 + Math.floor(Math.random() * 65),
      left: 15 + Math.floor(Math.random() * 65),
    });
    setReflexStart(performance.now());
    setReflexActive(true);
  }

  function hitReflex() {
    const next = hitsLeft - 1;
    if (next <= 0) {
      const ms = Math.round(performance.now() - reflexStart);
      setReflexActive(false);
      setReflexResult(ms);
      onSubmitScore("REFLEX", ms);
    } else {
      setHitsLeft(next);
      setTargetPos({
        top: 15 + Math.floor(Math.random() * 65),
        left: 15 + Math.floor(Math.random() * 65),
      });
    }
  }

  function startTyper() {
    setTyperPrompt(TYPER_PROMPTS[Math.floor(Math.random() * TYPER_PROMPTS.length)]);
    setTyperInput("");
    setTyperTypedChars(0);
    setTyperWpm(null);
    setTyperTimeLeft(TYPER_SECONDS);
    setTyperActive(true);
  }

  function handleTyperChange(val: string) {
    setTyperInput(val);
    if (val === typerPrompt) {
      setTyperTypedChars((count) => count + typerPrompt.length);
      setTyperPrompt(TYPER_PROMPTS[Math.floor(Math.random() * TYPER_PROMPTS.length)]);
      setTyperInput("");
    }
  }

  const board = leaderboards[gameId] ?? [];

  return (
    <div
      style={{
        position: "absolute",
        inset: "8%",
        background: "rgba(13, 16, 21, 0.97)",
        border: "1px solid #d97706",
        borderRadius: "8px",
        padding: "1rem",
        display: "flex",
        flexDirection: "column",
        gap: "0.7rem",
        zIndex: 10,
      }}
    >
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div className="row">
          <strong>Arcade Cabinet</strong>
          {(["REFLEX", "SNAKE", "TYPER"] as const).map((g) => (
            <button
              key={g}
              type="button"
              className={gameId === g ? "" : "secondary"}
              style={{ padding: "0.25rem 0.6rem", fontSize: "0.75rem" }}
              onClick={() => {
                setReflexActive(false);
                setSnakeActive(false);
                setTyperActive(false);
                setGameId(g);
              }}
            >
              {g}
            </button>
          ))}
        </div>
        <button className="secondary" onClick={onClose}>
          Close
        </button>
      </div>

      {gameId === "REFLEX" && (
        !reflexActive ? (
          <div className="row" style={{ justifyContent: "space-between", flex: 1 }}>
            <span className="muted">
              {reflexResult !== null
                ? `Finished in ${reflexResult} ms!`
                : "Click 5 targets as fast as possible."}
            </span>
            <button onClick={startReflex}>Start Run</button>
          </div>
        ) : (
          <div
            style={{
              position: "relative",
              flex: 1,
              background: "#090b0e",
              borderRadius: "6px",
              border: "1px solid rgba(255,255,255,0.1)",
            }}
          >
            <span className="muted mono" style={{ position: "absolute", top: 8, left: 10 }}>
              Left: {hitsLeft}
            </span>
            <button
              type="button"
              onClick={hitReflex}
              style={{
                position: "absolute",
                top: `${targetPos.top}%`,
                left: `${targetPos.left}%`,
                width: "26px",
                height: "26px",
                borderRadius: "50%",
                padding: 0,
                background: "#ea580c",
              }}
            />
          </div>
        )
      )}

      {gameId === "SNAKE" && (
        <div className="row" style={{ flex: 1, justifyContent: "center", gap: "1rem" }}>
          <canvas
            ref={snakeCanvasRef}
            width={SNAKE_GRID * SNAKE_CELL}
            height={SNAKE_GRID * SNAKE_CELL}
            style={{ width: 224, height: 224 }}
          />
          <div style={{ display: "flex", flexDirection: "column", gap: "0.5rem" }}>
            <strong>Byte Serpent</strong>
            <span className="muted mono">Score: {snakeScore ?? 0}</span>
            <span className="muted" style={{ fontSize: "0.78rem" }}>
              Use WASD / Arrows
            </span>
            <button
              onClick={() => {
                setSnakeScore(0);
                setSnakeActive(true);
              }}
              disabled={snakeActive}
            >
              {snakeActive ? "Playing..." : "Start Snake"}
            </button>
          </div>
        </div>
      )}

      {gameId === "TYPER" && (
        <div style={{ display: "flex", flexDirection: "column", gap: "0.6rem", flex: 1, justifyContent: "center" }}>
          {!typerActive ? (
            <div className="row" style={{ justifyContent: "space-between" }}>
              <span className="muted">
                {typerWpm !== null
                  ? `Speed: ${typerWpm} WPM!`
                  : "15-second terminal command sprint."}
              </span>
              <button onClick={startTyper}>Start Sprint</button>
            </div>
          ) : (
            <>
              <div className="row" style={{ justifyContent: "space-between" }}>
                <span className="muted mono">Time: {typerTimeLeft}s</span>
                <span className="muted mono">Chars: {typerTypedChars}</span>
              </div>
              <div
                className="mono"
                style={{
                  background: "#090b0e",
                  padding: "0.6rem",
                  borderRadius: "6px",
                  border: "1px solid rgba(255,255,255,0.1)",
                  color: "#f59e0b",
                  fontSize: "0.85rem",
                }}
              >
                {typerPrompt}
              </div>
              <input
                autoFocus
                className="mono"
                value={typerInput}
                onChange={(e) => handleTyperChange(e.target.value)}
                placeholder="Type exact command..."
              />
            </>
          )}
        </div>
      )}

      <div style={{ fontSize: "0.78rem" }} className="mono">
        <strong>{gameId} Top Scores:</strong>{" "}
        {board.length === 0 ? (
          <span className="muted">No scores yet.</span>
        ) : (
          board
            .slice(0, 5)
            .map(
              (s, idx) =>
                `#${idx + 1} ${s.username} (${s.score}${gameId === "REFLEX" ? "ms" : gameId === "TYPER" ? "wpm" : "pts"})`
            )
            .join(" • ")
        )}
      </div>
    </div>
  );
}
