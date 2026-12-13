package com.example.gamesaas.dto;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

// Small value objects exchanged over STOMP. Kept in one holder so the wire contract
// (and its JSON shape) lives in a single place.
public final class SocketDtos
{
    private SocketDtos()
    {}

    // Body the browser sends to /app/room.{id}.move
    public record MoveRequest(int x, int y)
    {}

    public record SeatRequest(int x, int y, boolean sit) {}

    // One player's live position. Stored in Redis, never in Postgres.
    public record PlayerState(Long userId, String username, int x, int y, String avatarStyle, boolean seated)
    {
        public PlayerState(Long userId, String username, int x, int y)
        {
            this(userId, username, x, y, null, false);
        }

        public PlayerState(Long userId, String username, int x, int y, String avatarStyle)
        {
            this(userId, username, x, y, avatarStyle, false);
        }
    }

    // Broadcast envelope: type JOINED | MOVED | LEFT, the actor, and the full snapshot.
    public record RoomEvent(String type, PlayerState actor, Collection<PlayerState> players)
    {}

    // Body the browser sends to /app/room.{id}.chat
    public record ChatRequest(String content)
    {}

    // Proximity chat broadcast (coordinates are server-authoritative, from Redis).
    public record ChatEvent(Long senderId, String senderUsername, String content, int x, int y, long timestamp)
    {}

    // Body the browser sends to /app/room.{id}.whisper
    public record WhisperRequest(String targetUsername, String content)
    {}

    // Private message delivered to the target's /user/queue/whispers subscription.
    public record WhisperEvent(String fromUsername, String toUsername, String content, long timestamp)
    {}

    // Floor plan broadcast (/topic/room.{id}.layout)
    public record LayoutEvent(String layoutJson, String updatedBy)
    {}

    // Body the browser sends to /app/room.{id}.arcade.score
    public record ArcadeScoreRequest(String gameId, Integer score, Integer timeMs)
    {}

    public record ArcadeScoreEntry(String username, int score)
    {}

    public record ArcadeEvent(String gameId, List<ArcadeScoreEntry> leaderboard)
    {}

    public record FriendChatRequest(String toUsername, String content)
    {}

    public record FriendGiftRequest(String toUsername, String itemKey, String message)
    {}

    // Delivered to /user/queue/friends across any room
    public record FriendEvent(String type, String fromUsername, String toUsername, String content, String itemKey, Long inventoryId, long timestamp)
    {}

    // Redisson's JSON codec only stores type info for non-final types, so a final record
    // read back out of Redis may be a plain Map. Normalize either shape to PlayerState.
    public static PlayerState toPlayerState(Object value)
    {
        if (value instanceof PlayerState state)
        {
            return state;
        }
        if (value instanceof Map<?, ?> map)
        {
            Long userId=map.get("userId") instanceof Number n ? n.longValue():null;
            String username=map.get("username")!=null ? map.get("username").toString():null;
            int x=map.get("x") instanceof Number xn ? xn.intValue():0;
            int y=map.get("y") instanceof Number yn ? yn.intValue():0;
            return new PlayerState(userId, username, x, y, map.get("avatarStyle") instanceof String style ? style : null,
                    Boolean.TRUE.equals(map.get("seated")));
        }
        return null;
    }

    public static Collection<PlayerState> snapshot(Collection<?> values)
    {
        List<PlayerState> players=new ArrayList<>(values.size());
        for (Object value:values)
        {
            PlayerState state=toPlayerState(value);
            if (state!=null)
            {
                players.add(state);
            }
        }
        return players;
    }
}
