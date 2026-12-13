package com.example.gamesaas.dto;

import java.util.List;

public record FloorTemplateResponse(String id, String label, String description, List<TileDto> tiles)
{}
