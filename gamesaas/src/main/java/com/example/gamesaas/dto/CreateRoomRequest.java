package com.example.gamesaas.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateRoomRequest(@NotBlank @Size(min = 2, max = 60) String name, @Min(2) @Max(50) Integer maxMembers, String template, String size)
{}
