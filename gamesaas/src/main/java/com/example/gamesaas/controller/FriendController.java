package com.example.gamesaas.controller;

import com.example.gamesaas.dto.FriendDtos.FriendRequestPayload;
import com.example.gamesaas.dto.FriendDtos.FriendResponse;
import com.example.gamesaas.dto.FriendDtos.InventoryItemResponse;
import com.example.gamesaas.dto.FriendDtos.PlaceInventoryRequest;
import com.example.gamesaas.model.User;
import com.example.gamesaas.service.FriendService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class FriendController
{
    private final FriendService friendService;

    public FriendController(FriendService friendService)
    {
        this.friendService=friendService;
    }

    @GetMapping("/friends")
    public ResponseEntity<List<FriendResponse>> listFriends(@AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(friendService.listFriends(user));
    }

    @PostMapping("/friends/request")
    public ResponseEntity<FriendResponse> sendRequest(@Valid @RequestBody FriendRequestPayload payload, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(friendService.sendRequest(payload.username(), user));
    }

    @PostMapping("/friends/{id}/accept")
    public ResponseEntity<FriendResponse> accept(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(friendService.acceptRequest(id, user));
    }

    @DeleteMapping("/friends/{id}")
    public ResponseEntity<Void> remove(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        friendService.removeOrDecline(id, user);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/inventory")
    public ResponseEntity<List<InventoryItemResponse>> listInventory(@AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(friendService.listInventory(user));
    }

    @PostMapping("/inventory/{id}/place")
    public ResponseEntity<InventoryItemResponse> placeItem(@PathVariable Long id, @Valid @RequestBody PlaceInventoryRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(friendService.placeInventoryItem(id, request.roomId(), request.x(), request.y(), user));
    }
}
