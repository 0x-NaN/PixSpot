package com.example.gamesaas.controller;

import com.example.gamesaas.dto.SocketDtos;
import com.example.gamesaas.dto.SocketDtos.ArcadeEvent;
import com.example.gamesaas.dto.SocketDtos.ArcadeScoreEntry;
import com.example.gamesaas.dto.SocketDtos.ArcadeScoreRequest;
import com.example.gamesaas.dto.SocketDtos.ChatEvent;
import com.example.gamesaas.dto.SocketDtos.ChatRequest;
import com.example.gamesaas.dto.SocketDtos.MoveRequest;
import com.example.gamesaas.dto.SocketDtos.PlayerState;
import com.example.gamesaas.dto.SocketDtos.RoomEvent;
import com.example.gamesaas.dto.SocketDtos.WhisperEvent;
import com.example.gamesaas.dto.SocketDtos.WhisperRequest;
import com.example.gamesaas.model.Room;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import com.example.gamesaas.service.RoomService;
import com.example.gamesaas.service.TelemetryService;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Controller
public class GameSocketController
{
    private static final int SPAWN_X=2;
    private static final int SPAWN_Y=2;
    private static final long MIN_MOVE_INTERVAL_MS=95;
    private static final long CHAT_WINDOW_MS=10_000;
    private static final int MAX_CHAT_PER_WINDOW=5;

    private final RedissonClient redissonClient;
    private final SimpMessagingTemplate messagingTemplate;
    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final RoomService roomService;
    private final TelemetryService telemetryService;

    private final Map<Long, Long> lastMoveMs=new ConcurrentHashMap<>();
    private final Map<Long, Deque<Long>> chatTimestamps=new ConcurrentHashMap<>();

    public GameSocketController(RedissonClient redissonClient, SimpMessagingTemplate messagingTemplate, RoomRepository roomRepository, RoomMemberRepository roomMemberRepository, RoomService roomService, TelemetryService telemetryService)
    {
        this.redissonClient=redissonClient;
        this.messagingTemplate=messagingTemplate;
        this.roomRepository=roomRepository;
        this.roomMemberRepository=roomMemberRepository;
        this.roomService=roomService;
        this.telemetryService=telemetryService;
    }

    @MessageMapping("/room.{roomId}.join")
    public void join(@DestinationVariable Long roomId, SimpMessageHeaderAccessor headerAccessor)
    {
        User user=currentUser(headerAccessor);

        // Join is once per entry, so a DB check here is fine (unlike move ticks).
        boolean guest="GUEST".equals(user.getRole());
        boolean demoGuest=guest && roomId.equals(roomService.getDemoRoomId());
        if (!roomMemberRepository.existsByRoomIdAndUserId(roomId, user.getId()) && !demoGuest)
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room");
        }

        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RMap<String, PlayerState> players=playersMap(roomId);
        String userKey=String.valueOf(user.getId());
        if (!players.containsKey(userKey) && players.size()>=room.getMaxMembers())
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room is full");
        }
        int spawnX=SPAWN_X, spawnY=SPAWN_Y;
        if (roomService.isBlocked(roomId, spawnX, spawnY))
        {
            spawnX=-1;
            for (int y=0; y<room.getGridHeight() && spawnX<0; y++)
            {
                for (int x=0; x<room.getGridWidth(); x++)
                {
                    if (!roomService.isBlocked(roomId, x, y)) { spawnX=x; spawnY=y; break; }
                }
            }
            if (spawnX<0) throw new ResponseStatusException(HttpStatus.CONFLICT, "The room has no open floor tiles");
        }
        PlayerState state=new PlayerState(user.getId(), user.getUsername(), spawnX, spawnY, user.getAvatarStyle());
        players.put(userKey, state);

        // Remember where this socket lives + the room bounds so move() never touches Postgres.
        Map<String,Object> sessionAttributes=headerAccessor.getSessionAttributes();
        if (sessionAttributes!=null)
        {
            sessionAttributes.put("userId", user.getId());
            sessionAttributes.put("roomId", roomId);
            sessionAttributes.put("gridWidth", room.getGridWidth());
            sessionAttributes.put("gridHeight", room.getGridHeight());
        }

        broadcast(roomId, new RoomEvent("JOINED", state, SocketDtos.snapshot(players.readAllValues())));
    }

    @MessageMapping("/room.{roomId}.move")
    public void move(@DestinationVariable Long roomId, MoveRequest move, SimpMessageHeaderAccessor headerAccessor)
    {
        Map<String,Object> sessionAttributes=headerAccessor.getSessionAttributes();
        if (sessionAttributes==null)
        {
            return;
        }

        // Reject moves addressed to a room this socket never joined.
        Object joinedRoom=sessionAttributes.get("roomId");
        if (!(joinedRoom instanceof Number joinedRoomId) || joinedRoomId.longValue()!=roomId)
        {
            return;
        }

        User user=currentUser(headerAccessor);
        long now=System.currentTimeMillis();
        var accepted=new java.util.concurrent.atomic.AtomicBoolean();
        lastMoveMs.compute(user.getId(), (id, previous)-> {
            if (previous!=null && now-previous<MIN_MOVE_INTERVAL_MS) return previous;
            accepted.set(true);
            return now;
        });
        if (!accepted.get())
        {
            telemetryService.moveDropped();
            return;
        }
        telemetryService.moveProcessed();

        int gridWidth=sessionAttributes.get("gridWidth") instanceof Number w ? w.intValue():24;
        int gridHeight=sessionAttributes.get("gridHeight") instanceof Number h ? h.intValue():16;

        int x=move.x(), y=move.y();
        var players=playersMap(roomId);
        String key=String.valueOf(user.getId());
        PlayerState current=SocketDtos.toPlayerState(players.get(key));

        // In-memory wall/furniture check (cache refreshed on layout save), no Postgres per tick.
        if (current==null || x<0 || y<0 || x>=gridWidth || y>=gridHeight ||
                Math.abs((long)x-current.x())+Math.abs((long)y-current.y())!=1 || roomService.isBlocked(roomId, x, y))
        {
            return;
        }

        PlayerState state=new PlayerState(user.getId(), user.getUsername(), x, y, user.getAvatarStyle());
        if (!players.replace(key, current, state)) return;

        broadcast(roomId, new RoomEvent("MOVED", state, SocketDtos.snapshot(players.readAllValues())));
    }

    @MessageMapping("/room.{roomId}.seat")
    public void seat(@DestinationVariable Long roomId, SocketDtos.SeatRequest request, SimpMessageHeaderAccessor headers)
    {
        if (!isJoined(roomId, headers)) return;
        Room room=roomRepository.findById(roomId).orElse(null);
        if (room==null) return;
        User user=currentUser(headers);
        var players=playersMap(roomId);
        String key=String.valueOf(user.getId());
        var lock=redissonClient.getLock("room:"+roomId+":seat-lock");
        lock.lock();
        try
        {
            PlayerState current=SocketDtos.toPlayerState(players.get(key));
            if (current==null || request.sit()==current.seated()) return;
            int x=request.x(), y=request.y();
            if (x<0 || y<0 || x>=room.getGridWidth() || y>=room.getGridHeight() ||
                    Math.abs((long)x-current.x())+Math.abs((long)y-current.y())!=1) return;
            if (request.sit())
            {
                if (!roomService.isSeat(room, x, y) || SocketDtos.snapshot(players.readAllValues()).stream()
                        .anyMatch(p -> p.seated() && p.x()==x && p.y()==y)) return;
            }
            else if (roomService.isBlocked(roomId, x, y)) return;
            PlayerState next=new PlayerState(user.getId(), user.getUsername(), x, y, user.getAvatarStyle(), request.sit());
            if (players.replace(key, current, next)) broadcast(roomId, new RoomEvent("MOVED", next, SocketDtos.snapshot(players.readAllValues())));
        }
        finally { lock.unlock(); }
    }

    @MessageMapping("/room.{roomId}.chat")
    public void chat(@DestinationVariable Long roomId, ChatRequest request, SimpMessageHeaderAccessor headerAccessor)
    {
        if (!isJoined(roomId, headerAccessor))
        {
            return;
        }

        User user=currentUser(headerAccessor);
        if (!allowChat(user.getId()))
        {
            telemetryService.chatDropped();
            return;
        }
        String content=request.content()==null ? "" : request.content().trim();
        if (content.isEmpty())
        {
            return;
        }
        if (content.length()>300)
        {
            content=content.substring(0, 300);
        }
        content=escape(content);

        RMap<String, PlayerState> players=playersMap(roomId);
        // Authoritative position: never trust coordinates from the chat payload.
        PlayerState sender=SocketDtos.toPlayerState(players.get(String.valueOf(user.getId())));
        if (sender==null)
        {
            return;
        }

        ChatEvent event=new ChatEvent(user.getId(), user.getUsername(), content, sender.x(), sender.y(), System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/room."+roomId+".chat", event);
    }

    @MessageMapping("/room.{roomId}.whisper")
    public void whisper(@DestinationVariable Long roomId, WhisperRequest request, SimpMessageHeaderAccessor headerAccessor)
    {
        if (!isJoined(roomId, headerAccessor))
        {
            return;
        }

        User user=currentUser(headerAccessor);
        if (!allowChat(user.getId()))
        {
            telemetryService.chatDropped();
            return;
        }
        String targetUsername=request.targetUsername()==null ? "" : request.targetUsername().trim();
        String content=request.content()==null ? "" : request.content().trim();
        if (targetUsername.isEmpty() || content.isEmpty())
        {
            return;
        }
        if (content.length()>300)
        {
            content=content.substring(0, 300);
        }
        content=escape(content);

        RMap<String, PlayerState> players=playersMap(roomId);
        PlayerState sender=null;
        PlayerState target=null;
        for (PlayerState p:SocketDtos.snapshot(players.readAllValues()))
        {
            if (p.userId()!=null && p.userId().equals(user.getId()))
            {
                sender=p;
            }
            if (p.username()!=null && p.username().equalsIgnoreCase(targetUsername))
            {
                target=p;
            }
        }
        // Only active occupants of the same room can whisper each other.
        if (sender==null || target==null)
        {
            return;
        }

        WhisperEvent event=new WhisperEvent(user.getUsername(), target.username(), content, System.currentTimeMillis());
        messagingTemplate.convertAndSendToUser(target.username(), "/queue/whispers", event);
        if (!target.username().equals(user.getUsername()))
        {
            messagingTemplate.convertAndSendToUser(user.getUsername(), "/queue/whispers", event);
        }
    }

    @MessageMapping("/room.{roomId}.arcade.score")
    public void arcadeScore(@DestinationVariable Long roomId, ArcadeScoreRequest request, SimpMessageHeaderAccessor headerAccessor)
    {
        if (!isJoined(roomId, headerAccessor))
        {
            return;
        }
        String gameId=(request.gameId()==null || request.gameId().isBlank()) ? "REFLEX" : request.gameId().trim().toUpperCase();
        if (!"REFLEX".equals(gameId) && !"SNAKE".equals(gameId) && !"TYPER".equals(gameId))
        {
            return;
        }
        int score=request.score()!=null ? request.score() : (request.timeMs()!=null ? request.timeMs() : 0);
        boolean lowerWins="REFLEX".equals(gameId);
        // Reject physically impossible Reflex runs or zero/negative scores.
        if (lowerWins ? score<250 : score<1)
        {
            return;
        }

        User user=currentUser(headerAccessor);
        RMap<String, PlayerState> players=playersMap(roomId);
        if (!players.containsKey(String.valueOf(user.getId())))
        {
            return;
        }

        RMap<String, Integer> arcade=redissonClient.getMap("room:"+roomId+":arcade:"+gameId);
        Integer existingBest=arcade.get(user.getUsername());
        boolean isBetter=existingBest==null || (lowerWins ? score<existingBest : score>existingBest);
        if (isBetter)
        {
            arcade.put(user.getUsername(), score);
        }

        Comparator<ArcadeScoreEntry> comparator=lowerWins
                ? Comparator.comparingInt(ArcadeScoreEntry::score)
                : Comparator.comparingInt(ArcadeScoreEntry::score).reversed();

        List<ArcadeScoreEntry> leaderboard=arcade.readAllMap().entrySet().stream()
                .map(entry->new ArcadeScoreEntry(entry.getKey(), entry.getValue()))
                .sorted(comparator)
                .limit(10)
                .toList();

        messagingTemplate.convertAndSend("/topic/room."+roomId+".arcade", new ArcadeEvent(gameId, leaderboard));
    }

    public void clearRateState(Long userId)
    {
        if (userId!=null)
        {
            lastMoveMs.remove(userId);
            chatTimestamps.remove(userId);
        }
    }

    private boolean allowChat(Long userId)
    {
        long now=System.currentTimeMillis();
        Deque<Long> timestamps=chatTimestamps.computeIfAbsent(userId, ignored->new ArrayDeque<>());
        synchronized (timestamps)
        {
            while (!timestamps.isEmpty() && now-timestamps.peekFirst()>CHAT_WINDOW_MS)
            {
                timestamps.pollFirst();
            }
            if (timestamps.size()>=MAX_CHAT_PER_WINDOW)
            {
                return false;
            }
            timestamps.addLast(now);
        }
        telemetryService.chatProcessed();
        return true;
    }

    private String escape(String value)
    {
        return value.replace("<", "&lt;").replace(">", "&gt;");
    }

    private boolean isJoined(Long roomId, SimpMessageHeaderAccessor headerAccessor)
    {
        Map<String,Object> sessionAttributes=headerAccessor.getSessionAttributes();
        if (sessionAttributes==null)
        {
            return false;
        }
        Object joinedRoom=sessionAttributes.get("roomId");
        return joinedRoom instanceof Number joinedRoomId && joinedRoomId.longValue()==roomId;
    }

    private RMap<String, PlayerState> playersMap(Long roomId)
    {
        return redissonClient.getMap("room:"+roomId+":players");
    }

    private void broadcast(Long roomId, RoomEvent event)
    {
        messagingTemplate.convertAndSend("/topic/room."+roomId, event);
    }

    private User currentUser(SimpMessageHeaderAccessor headerAccessor)
    {
        // Gotcha 2: reuse the User attached at CONNECT, so move ticks don't hit Postgres.
        Authentication authentication=(Authentication) headerAccessor.getUser();
        return (User) authentication.getPrincipal();
    }
}
