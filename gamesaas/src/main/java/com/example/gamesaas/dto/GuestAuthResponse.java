package com.example.gamesaas.dto;

public record GuestAuthResponse(String token, UserResponse user, RoomResponse demoRoom)
{}
