package com.example.gamesaas.controller;

import com.example.gamesaas.dto.SocketDtos.FriendChatRequest;
import com.example.gamesaas.dto.SocketDtos.FriendGiftRequest;
import com.example.gamesaas.model.User;
import com.example.gamesaas.service.FriendService;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

@Controller
public class FriendSocketController
{
    private final FriendService friendService;

    public FriendSocketController(FriendService friendService)
    {
        this.friendService=friendService;
    }

    @MessageMapping("/friends.chat")
    public void chat(FriendChatRequest request, SimpMessageHeaderAccessor headerAccessor)
    {
        User user=currentUser(headerAccessor);
        if (user!=null && request!=null)
        {
            friendService.sendFriendChat(request.toUsername(), request.content(), user);
        }
    }

    @MessageMapping("/friends.gift")
    public void gift(FriendGiftRequest request, SimpMessageHeaderAccessor headerAccessor)
    {
        User user=currentUser(headerAccessor);
        if (user!=null && request!=null)
        {
            friendService.sendGift(request.toUsername(), request.itemKey(), request.message(), user);
        }
    }

    private User currentUser(SimpMessageHeaderAccessor headerAccessor)
    {
        if (headerAccessor.getUser() instanceof Authentication auth && auth.getPrincipal() instanceof User user)
        {
            return user;
        }
        return null;
    }
}
