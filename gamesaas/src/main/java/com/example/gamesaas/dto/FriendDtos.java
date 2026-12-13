package com.example.gamesaas.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class FriendDtos
{
    private FriendDtos()
    {}

    public record FriendRequestPayload(@NotBlank String username)
    {}

    public record FriendResponse(Long friendshipId, Long userId, String username, String status, boolean incoming)
    {}

    public record InventoryItemResponse(Long id, String itemKey, String giftedByUsername, Long placedRoomId, Instant createdAt)
    {}

    public record PlaceInventoryRequest(@NotNull Long roomId, int x, int y)
    {}
}
