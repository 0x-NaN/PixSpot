package com.example.gamesaas.listener;

import com.example.gamesaas.controller.GameSocketController;
import com.example.gamesaas.dto.SocketDtos;
import com.example.gamesaas.dto.SocketDtos.PlayerState;
import com.example.gamesaas.dto.SocketDtos.RoomEvent;
import com.example.gamesaas.service.TelemetryService;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;

@Component
public class WebSocketEventListener
{
    private final RedissonClient redissonClient;
    private final SimpMessagingTemplate messagingTemplate;
    private final TelemetryService telemetryService;
    private final GameSocketController gameSocketController;

    public WebSocketEventListener(RedissonClient redissonClient, SimpMessagingTemplate messagingTemplate, TelemetryService telemetryService, GameSocketController gameSocketController)
    {
        this.redissonClient=redissonClient;
        this.messagingTemplate=messagingTemplate;
        this.telemetryService=telemetryService;
        this.gameSocketController=gameSocketController;
    }

    @EventListener
    public void handleConnect(SessionConnectedEvent event)
    {
        telemetryService.socketOpened();
    }

    @EventListener
    public void handleDisconnect(SessionDisconnectEvent event)
    {
        telemetryService.socketClosed();
        StompHeaderAccessor accessor=StompHeaderAccessor.wrap(event.getMessage());
        Map<String,Object> sessionAttributes=accessor.getSessionAttributes();
        if (sessionAttributes==null)
        {
            return;
        }

        Object authUserId=sessionAttributes.get("authUserId");
        if (authUserId instanceof Number id)
        {
            gameSocketController.clearRateState(id.longValue());
        }

        Object userIdValue=sessionAttributes.get("userId");
        Object roomIdValue=sessionAttributes.get("roomId");
        if (!(userIdValue instanceof Number userId) || !(roomIdValue instanceof Number roomId))
        {
            return;
        }
        gameSocketController.clearRateState(userId.longValue());

        RMap<String, PlayerState> players=redissonClient.getMap("room:"+roomId.longValue()+":players");
        Object removedRaw=players.remove(String.valueOf(userId.longValue()));
        PlayerState removed=SocketDtos.toPlayerState(removedRaw);

        if (removed!=null)
        {
            messagingTemplate.convertAndSend("/topic/room."+roomId.longValue(), new RoomEvent("LEFT", removed, SocketDtos.snapshot(players.readAllValues())));
        }
    }
}
