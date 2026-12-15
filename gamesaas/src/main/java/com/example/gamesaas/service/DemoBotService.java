package com.example.gamesaas.service;

import com.example.gamesaas.dto.SocketDtos;
import com.example.gamesaas.dto.SocketDtos.ChatEvent;
import com.example.gamesaas.dto.SocketDtos.PlayerState;
import com.example.gamesaas.dto.SocketDtos.RoomEvent;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

@Service
public class DemoBotService
{
    public static final long BOT_USER_ID=-1L;
    private static final String BOT_USERNAME="OfficeBot";
    private static final double PROXIMITY_RADIUS=5.0;
    private static final int TIP_INTERVAL_TICKS=8;
    private static final int IDLE_BACKOFF_TICKS=9; // Check every 15s instead of 1.5s when empty

    private static final List<int[]> PATROL_PATH=List.of(
            new int[]{4, 5}, new int[]{5, 5}, new int[]{6, 5}, new int[]{7, 5},
            new int[]{8, 5}, new int[]{9, 5}, new int[]{10, 5}, new int[]{10, 6},
            new int[]{10, 7}, new int[]{10, 8}, new int[]{9, 8}, new int[]{8, 8},
            new int[]{7, 8}, new int[]{6, 8}, new int[]{5, 8}, new int[]{4, 8},
            new int[]{4, 7}, new int[]{4, 6}
    );

    private static final List<String> TIPS=List.of(
            "Welcome to Public Demo Office! Walk within 5 tiles of anyone to chat.",
            "Try /w + Tab to send a private 1:1 whisper to someone online.",
            "Step onto the purple PLAY tile to race the 5-target Arcade challenge!",
            "Toggle Focus Shield or step on a POD tile to mute chat without missing whispers."
    );

    private final RoomService roomService;
    private final RedissonClient redissonClient;
    private final SimpMessagingTemplate messagingTemplate;

    private int patrolIndex=0;
    private int ticksSinceTip=6;
    private int tipIndex=0;
    private int idleSkipRemaining=0;
    private boolean botPresent=true;

    public DemoBotService(RoomService roomService, RedissonClient redissonClient, SimpMessagingTemplate messagingTemplate)
    {
        this.roomService=roomService;
        this.redissonClient=redissonClient;
        this.messagingTemplate=messagingTemplate;
    }

    @Scheduled(fixedDelay=1500)
    public void patrolTick()
    {
        if (idleSkipRemaining>0)
        {
            idleSkipRemaining--;
            return;
        }

        Long roomId=roomService.getDemoRoomId();
        if (roomId==null)
        {
            return;
        }

        RMap<String, PlayerState> players=redissonClient.getMap("room:"+roomId+":players");
        Collection<PlayerState> occupants=SocketDtos.snapshot(players.readAllValues());

        List<PlayerState> humans=occupants.stream()
                .filter(p->p.userId()!=null && p.userId()!=BOT_USER_ID)
                .toList();

        String botKey=String.valueOf(BOT_USER_ID);
        if (humans.isEmpty())
        {
            if (botPresent)
            {
                Object removed=players.remove(botKey);
                botPresent=false;
                if (removed!=null)
                {
                    PlayerState leftBot=SocketDtos.toPlayerState(removed);
                    if (leftBot!=null)
                    {
                        messagingTemplate.convertAndSend("/topic/room."+roomId, new RoomEvent("LEFT", leftBot, SocketDtos.snapshot(players.readAllValues())));
                    }
                }
            }
            ticksSinceTip=6;
            idleSkipRemaining=IDLE_BACKOFF_TICKS;
            return;
        }

        int[] target=nextWalkablePoint(roomId);
        if (target==null)
        {
            return;
        }

        PlayerState botState=new PlayerState(BOT_USER_ID, BOT_USERNAME, target[0], target[1]);
        players.put(botKey, botState);

        String eventType=botPresent ? "MOVED" : "JOINED";
        botPresent=true;
        messagingTemplate.convertAndSend("/topic/room."+roomId, new RoomEvent(eventType, botState, SocketDtos.snapshot(players.readAllValues())));

        ticksSinceTip++;
        if (ticksSinceTip>=TIP_INTERVAL_TICKS)
        {
            boolean humanNearby=humans.stream().anyMatch(h->Math.hypot(h.x()-botState.x(), h.y()-botState.y())<=PROXIMITY_RADIUS);
            if (humanNearby)
            {
                String tip=TIPS.get(tipIndex%TIPS.size());
                tipIndex++;
                ticksSinceTip=0;
                ChatEvent chat=new ChatEvent(BOT_USER_ID, BOT_USERNAME, tip, botState.x(), botState.y(), System.currentTimeMillis());
                messagingTemplate.convertAndSend("/topic/room."+roomId+".chat", chat);
            }
        }
    }

    private int[] nextWalkablePoint(Long roomId)
    {
        for (int attempt=0; attempt<PATROL_PATH.size(); attempt++)
        {
            int[] candidate=PATROL_PATH.get(patrolIndex);
            patrolIndex=(patrolIndex+1)%PATROL_PATH.size();
            if (!roomService.isBlocked(roomId, candidate[0], candidate[1]))
            {
                return candidate;
            }
        }
        return null;
    }
}