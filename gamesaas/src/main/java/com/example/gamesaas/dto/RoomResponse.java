package com.example.gamesaas.dto;

public record RoomResponse(
    Long id,
    String name,
    String code,
    int maxMembers,
    long memberCount,
    int gridWidth,
    int gridHeight,
    String layoutJson,
    String callerRole
) {}
