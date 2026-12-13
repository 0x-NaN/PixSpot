package com.example.gamesaas.dto;

import jakarta.validation.constraints.NotBlank;

public record JoinRoomRequest(@NotBlank String code)
{}
