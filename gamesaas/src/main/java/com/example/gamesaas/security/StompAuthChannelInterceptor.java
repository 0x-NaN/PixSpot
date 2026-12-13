package com.example.gamesaas.security;

import com.example.gamesaas.model.Room;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import com.example.gamesaas.repository.UserRepository;
import com.example.gamesaas.service.RoomService;
import io.jsonwebtoken.Claims;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;
import java.util.Map;

@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor
{
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final RoomRepository roomRepository;

    public StompAuthChannelInterceptor(JwtService jwtService, UserRepository userRepository, RoomMemberRepository roomMemberRepository, RoomRepository roomRepository)
    {
        this.jwtService=jwtService;
        this.userRepository=userRepository;
        this.roomMemberRepository=roomMemberRepository;
        this.roomRepository=roomRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel)
    {
        StompHeaderAccessor accessor=MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor==null || accessor.getCommand()==null)
        {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand()) || StompCommand.STOMP.equals(accessor.getCommand()))
        {
            authenticate(accessor);
        }
        else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand()))
        {
            authorizeSubscription(accessor);
        }
        else if (StompCommand.SEND.equals(accessor.getCommand()))
        {
            String destination=accessor.getDestination();
            if (currentUser(accessor)==null || destination==null || !destination.startsWith("/app/"))
            {
                throw new MessageDeliveryException("Client messages must target the application");
            }
        }

        return message;
    }

    private void authenticate(StompHeaderAccessor accessor)
    {
        String header=accessor.getFirstNativeHeader("Authorization");
        if (header==null || !header.startsWith("Bearer "))
        {
            throw new MessageDeliveryException("Missing or invalid Authorization header");
        }

        String username;
        User user;
        try
        {
            Claims claims=jwtService.extractAllClaims(header.substring(7));
            username=claims.getSubject();

            if ("GUEST".equals(claims.get("role", String.class)))
            {
                // Guests have no Postgres row; keep the synthetic principal in-memory.
                user=new User();
                Number guestId=claims.get("guestId", Number.class);
                user.setId(guestId!=null ? guestId.longValue():0L);
                user.setUsername(username);
                user.setPasswordHash("");
                user.setRole("GUEST");
            }
            else
            {
                user=userRepository.findByUsername(username).orElseThrow(()->new MessageDeliveryException("User not found"));
            }
        }
        catch (MessageDeliveryException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new MessageDeliveryException("Invalid or expired token");
        }

        List<SimpleGrantedAuthority> authorities=List.of(new SimpleGrantedAuthority("ROLE_"+user.getRole()));
        accessor.setUser(new UsernamePasswordAuthenticationToken(user, null, authorities));

        // Cache the id on the session so SUBSCRIBE/DISCONNECT don't need a token re-parse.
        Map<String,Object> sessionAttributes=accessor.getSessionAttributes();
        if (sessionAttributes!=null)
        {
            sessionAttributes.put("authUserId", user.getId());
            if ("GUEST".equals(user.getRole()))
            {
                sessionAttributes.put("guestPrincipal", user);
            }
        }
    }

    private void authorizeSubscription(StompHeaderAccessor accessor)
    {
        String destination=accessor.getDestination();
        User user=currentUser(accessor);
        if (user==null) throw new MessageDeliveryException("Unauthorized");
        if ("/user/queue/whispers".equals(destination)
                || ("/user/queue/friends".equals(destination) && !"GUEST".equals(user.getRole())))
        {
            return;
        }
        if (destination==null || !destination.matches("/topic/room\\.[1-9][0-9]*(\\.(chat|layout|members|arcade|lighting))?"))
        {
            throw new MessageDeliveryException("Invalid subscription destination");
        }

        long roomId;
        try
        {
            // Handles both /topic/room.{id} and sub-topics like /topic/room.{id}.chat.
            String rest=destination.substring("/topic/room.".length());
            int dot=rest.indexOf('.');
            String idPart=dot>=0 ? rest.substring(0, dot):rest;
            roomId=Long.parseLong(idPart);
        }
        catch (NumberFormatException e)
        {
            throw new MessageDeliveryException("Invalid room destination");
        }

        if ("GUEST".equals(user.getRole()))
        {
            // Guests never have a room_members row: only the public demo room is reachable.
            Long demoRoomId=roomRepository.findByCode(RoomService.DEMO_CODE).map(Room::getId).orElse(null);
            if (demoRoomId==null || demoRoomId!=roomId)
            {
                throw new MessageDeliveryException("Guests may only subscribe to the demo room");
            }
            return;
        }

        if (!roomMemberRepository.existsByRoomIdAndUserId(roomId, user.getId()))
        {
            throw new MessageDeliveryException("Not a member of this room");
        }
    }

    private User currentUser(StompHeaderAccessor accessor)
    {
        Principal principal=accessor.getUser();
        if (principal instanceof Authentication authentication && authentication.getPrincipal() instanceof User user)
        {
            return user;
        }

        // Fallback: some transports don't re-attach the Principal on SUBSCRIBE frames.
        Map<String,Object> sessionAttributes=accessor.getSessionAttributes();
        if (sessionAttributes!=null)
        {
            if (sessionAttributes.get("guestPrincipal") instanceof User guest)
            {
                return guest;
            }
            if (sessionAttributes.get("authUserId") instanceof Number userId)
            {
                return userRepository.findById(userId.longValue()).orElse(null);
            }
        }
        return null;
    }
}
