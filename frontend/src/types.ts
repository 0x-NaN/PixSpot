export interface UserResponse {
  id: number;
  username: string;
  role: string;
  avatarStyle?: string | null;
}

export interface AuthResponse {
  token: string;
  user: UserResponse;
}

export interface RoomResponse {
  id: number;
  name: string;
  code: string | null;
  maxMembers: number;
  memberCount: number;
  gridWidth: number;
  gridHeight: number;
  layoutJson: string;
  callerRole?: string;
}

export interface GuestAuthResponse {
  token: string;
  user: UserResponse;
  demoRoom: RoomResponse;
}

export interface PlayerState {
  userId: number;
  username: string;
  x: number;
  y: number;
  avatarStyle?: string | null;
  seated?: boolean;
}

export interface RoomEvent {
  type: "JOINED" | "MOVED" | "LEFT" | "CLOSED";
  actor: PlayerState | null;
  players: PlayerState[];
}

export interface ChatEvent {
  senderId: number;
  senderUsername: string;
  content: string;
  x: number;
  y: number;
  timestamp: number;
}

export interface WhisperEvent {
  fromUsername: string;
  toUsername: string;
  content: string;
  timestamp: number;
}

export type TileType = "WALL" | "DESK" | "ARCADE" | "FOCUS" | "FURNITURE" | "DECOR";

export interface TileItem {
  x: number;
  y: number;
  type: TileType;
  meta?: string;
}

export interface FloorTemplateResponse {
  id: string;
  label: string;
  description: string;
  tiles: TileItem[];
}

export interface RoomMemberResponse {
  userId: number;
  username: string;
  role: string;
}

export interface LayoutEvent {
  layoutJson: string;
  updatedBy: string;
}

export interface ArcadeScoreEntry {
  username: string;
  score: number;
}

export interface ArcadeEvent {
  gameId: string;
  leaderboard: ArcadeScoreEntry[];
}

export interface TelemetrySnapshot {
  instanceId: string;
  environment: string;
  activeSockets: number;
  activePlayers: number;
  activeRooms: number;
  totalMoveFrames: number;
  totalChatFrames: number;
  droppedMoveFrames: number;
  droppedChatFrames: number;
  totalUsers: number;
  totalRooms: number;
  totalMemberships: number;
  hikariActive: number;
  hikariIdle: number;
  hikariAwaiting: number;
  redisPingMs: number;
  redisUsedMemory: string;
  redisOpsPerSec: number;
  heapUsedMb: number;
  heapMaxMb: number;
}

export interface FriendResponse {
  friendshipId: number;
  userId: number;
  username: string;
  status: "PENDING" | "ACCEPTED";
  incoming: boolean;
}

export interface InventoryItemResponse {
  id: number;
  itemKey: string;
  giftedByUsername: string;
  placedRoomId: number | null;
  createdAt: string;
}

export interface FriendEvent {
  type: "CHAT" | "GIFT_RECEIVED" | "FRIEND_REQUEST" | "FRIEND_ACCEPTED";
  fromUsername: string;
  toUsername: string;
  content: string | null;
  itemKey: string | null;
  inventoryId: number | null;
  timestamp: number;
}
