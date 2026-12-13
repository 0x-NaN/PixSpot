package com.example.gamesaas.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record UpdateLayoutRequest(@NotNull List<TileDto> tiles)
{}
