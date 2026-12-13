package com.example.gamesaas;

import com.example.gamesaas.controller.GameSocketController;
import com.example.gamesaas.dto.SocketDtos.ChatEvent;
import com.example.gamesaas.dto.SocketDtos.ChatRequest;
import com.example.gamesaas.dto.SocketDtos.MoveRequest;
import com.example.gamesaas.dto.SocketDtos.PlayerState;
import com.example.gamesaas.dto.SocketDtos.RoomEvent;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import com.example.gamesaas.service.RoomService;
import com.example.gamesaas.service.TelemetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GameSocketControllerMovementTests {

    @Mock
    private RedissonClient redissonClient;

    @Mock
    @SuppressWarnings("rawtypes")
    private RMap playersMap;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private RoomMemberRepository roomMemberRepository;

    @Mock
    private RoomService roomService;

    @Mock
    private TelemetryService telemetryService;

    private GameSocketController controller;
    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        controller = new GameSocketController(
                redissonClient,
                messagingTemplate,
                roomRepository,
                roomMemberRepository,
                roomService,
                telemetryService
        );

        user = mock(User.class);
        lenient().when(user.getId()).thenReturn(1L);
        lenient().when(user.getUsername()).thenReturn("0x-NaN");
        lenient().when(user.getAvatarStyle()).thenReturn("blue-none");

        lenient().when(redissonClient.getMap("room:1:players")).thenReturn(playersMap);
    }

    private SimpMessageHeaderAccessor joinedHeaders(long roomId, int width, int height) {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create();
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("roomId", roomId);
        attrs.put("gridWidth", width);
        attrs.put("gridHeight", height);
        headers.setSessionAttributes(attrs);

        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(user);
        headers.setUser(auth);
        return headers;
    }

    @Test
    @SuppressWarnings("unchecked")
    void validCardinalStep_updatesRedisAndBroadcastsMovedEvent() {
        PlayerState current = new PlayerState(1L, "0x-NaN", 2, 2, "blue-none");
        PlayerState updated = new PlayerState(1L, "0x-NaN", 3, 2, "blue-none");

        when(playersMap.get("1")).thenReturn(current);
        when(roomService.isBlocked(1L, 3, 2)).thenReturn(false);
        when(playersMap.replace("1", current, updated)).thenReturn(true);
        when(playersMap.readAllValues()).thenReturn(List.of(updated));

        controller.move(1L, new MoveRequest(3, 2), joinedHeaders(1L, 24, 16));

        verify(telemetryService).moveProcessed();
        verify(playersMap).replace("1", current, updated);

        ArgumentCaptor<RoomEvent> captor = ArgumentCaptor.forClass(RoomEvent.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/room.1"), captor.capture());
        assertEquals("MOVED", captor.getValue().type());
        assertEquals(3, captor.getValue().actor().x());
        assertEquals(2, captor.getValue().actor().y());
    }

    @Test
    @SuppressWarnings("unchecked")
    void multiTileTeleport_isRejectedWithoutBroadcast() {
        PlayerState current = new PlayerState(1L, "0x-NaN", 2, 2, "blue-none");
        when(playersMap.get("1")).thenReturn(current);

        controller.move(1L, new MoveRequest(6, 2), joinedHeaders(1L, 24, 16));

        verify(playersMap, never()).replace(anyString(), any(), any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void diagonalMove_isRejectedWithoutBroadcast() {
        PlayerState current = new PlayerState(1L, "0x-NaN", 2, 2, "blue-none");
        when(playersMap.get("1")).thenReturn(current);

        controller.move(1L, new MoveRequest(3, 3), joinedHeaders(1L, 24, 16));

        verify(playersMap, never()).replace(anyString(), any(), any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void outOfBoundsMove_isRejectedWithoutBroadcast() {
        PlayerState edgePlayer = new PlayerState(1L, "0x-NaN", 0, 2, "blue-none");
        when(playersMap.get("1")).thenReturn(edgePlayer);

        controller.move(1L, new MoveRequest(-1, 2), joinedHeaders(1L, 24, 16));

        verify(playersMap, never()).replace(anyString(), any(), any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void blockedTileCollision_isRejectedWithoutBroadcast() {
        PlayerState current = new PlayerState(1L, "0x-NaN", 2, 2, "blue-none");
        when(playersMap.get("1")).thenReturn(current);
        when(roomService.isBlocked(1L, 3, 2)).thenReturn(true);

        controller.move(1L, new MoveRequest(3, 2), joinedHeaders(1L, 24, 16));

        verify(playersMap, never()).replace(anyString(), any(), any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void moveAddressedToUnjoinedRoom_isIgnored() {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create();
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("roomId", 1L);
        headers.setSessionAttributes(attrs);

        controller.move(99L, new MoveRequest(3, 2), headers);

        verify(playersMap, never()).replace(anyString(), any(), any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rapidMoveBurstWithin95Ms_isThrottledAndCountedAsDropped() {
        PlayerState start = new PlayerState(1L, "0x-NaN", 2, 2, "blue-none");
        PlayerState step1 = new PlayerState(1L, "0x-NaN", 3, 2, "blue-none");

        when(playersMap.get("1")).thenReturn(start);
        when(roomService.isBlocked(1L, 3, 2)).thenReturn(false);
        when(playersMap.replace("1", start, step1)).thenReturn(true);
        when(playersMap.readAllValues()).thenReturn(List.of(step1));

        SimpMessageHeaderAccessor headers = joinedHeaders(1L, 24, 16);
        controller.move(1L, new MoveRequest(3, 2), headers);
        controller.move(1L, new MoveRequest(4, 2), headers);

        verify(telemetryService, times(1)).moveProcessed();
        verify(telemetryService, times(1)).moveDropped();
        verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/room.1"), any(RoomEvent.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void chatEscapesHtmlTagsAndEnforcesRateWindow() {
        PlayerState sender = new PlayerState(1L, "0x-NaN", 5, 5, "blue-none");
        when(playersMap.get("1")).thenReturn(sender);

        SimpMessageHeaderAccessor headers = joinedHeaders(1L, 24, 16);
        for (int i = 0; i < 7; i++) {
            controller.chat(1L, new ChatRequest("<script>msg" + i + "</script>"), headers);
        }

        ArgumentCaptor<ChatEvent> captor = ArgumentCaptor.forClass(ChatEvent.class);
        verify(messagingTemplate, times(5)).convertAndSend(eq("/topic/room.1.chat"), captor.capture());
        verify(telemetryService, times(2)).chatDropped();
        assertEquals("&lt;script&gt;msg0&lt;/script&gt;", captor.getAllValues().get(0).content());
    }
}