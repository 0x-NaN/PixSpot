package com.example.gamesaas.dto;

import com.example.gamesaas.model.RoomRole;
import jakarta.validation.constraints.NotNull;

public record UpdateMemberRoleRequest(@NotNull RoomRole role)
{}
