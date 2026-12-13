package com.example.gamesaas.service;

import com.example.gamesaas.model.Room;
import com.example.gamesaas.model.RoomRole;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

@Service
public class RoomLightingService
{
    private static final LocalTime DAWN=LocalTime.of(6, 0);
    private static final LocalTime DUSK=LocalTime.of(19, 0);
    private final RoomRepository rooms;
    private final RoomMemberRepository members;
    private final SimpMessagingTemplate messaging;

    public RoomLightingService(RoomRepository rooms, RoomMemberRepository members, SimpMessagingTemplate messaging)
    {
        this.rooms=rooms;
        this.members=members;
        this.messaging=messaging;
    }

    public record Lighting(String timeZone, long serverTime, Long lightsOnUntil) {}

    @Transactional(readOnly=true)
    public Lighting get(Long id, User user)
    {
        Room room=load(id, false);
        authorize(room, user, false);
        return snapshot(room);
    }

    @Transactional
    public Lighting setTimeZone(Long id, User user, String timeZone)
    {
        Room room=load(id, true);
        authorize(room, user, true);
        if (!"UTC".equals(timeZone) && !ZoneId.getAvailableZoneIds().contains(timeZone))
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid browser time zone");
        }
        if (timeZone.equals(room.getLightingZone())) return snapshot(room);
        room.setLightingZone(timeZone);
        room.setLightsOnUntil(null);
        return broadcast(room);
    }

    @Transactional
    public Lighting setLights(Long id, User user, boolean on)
    {
        Room room=load(id, true);
        authorize(room, user, false);
        var local=Instant.now().atZone(ZoneId.of(zone(room)));
        var time=local.toLocalTime();
        if (!time.isBefore(DAWN) && time.isBefore(DUSK))
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The switch is available after dark");
        }
        var morning=time.isBefore(DAWN) ? local.toLocalDate() : local.toLocalDate().plusDays(1);
        room.setLightsOnUntil(on ? morning.atTime(DAWN).atZone(local.getZone()).toInstant() : null);
        return broadcast(room);
    }

    private Room load(Long id, boolean lock)
    {
        return (lock ? rooms.findForLightingUpdate(id) : rooms.findById(id))
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void authorize(Room room, User user, boolean ownerOnly)
    {
        if (RoomService.DEMO_CODE.equals(room.getCode()) && !ownerOnly && "GUEST".equals(user.getRole())) return;
        if (!"GUEST".equals(user.getRole()))
        {
            var member=members.findByRoomIdAndUserId(room.getId(), user.getId());
            if (member.isPresent() && (!ownerOnly || member.get().getRole()==RoomRole.OWNER)) return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private static String zone(Room room)
    {
        return room.getLightingZone()==null ? "UTC" : room.getLightingZone();
    }

    private static Lighting snapshot(Room room)
    {
        var expiry=room.getLightsOnUntil();
        return new Lighting(zone(room), System.currentTimeMillis(), expiry==null ? null : expiry.toEpochMilli());
    }

    private Lighting broadcast(Room room)
    {
        var lighting=snapshot(room);
        Long id=room.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit()
            {
                messaging.convertAndSend("/topic/room."+id+".lighting", lighting);
            }
        });
        return lighting;
    }
}
