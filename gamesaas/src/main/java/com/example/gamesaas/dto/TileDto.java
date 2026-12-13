package com.example.gamesaas.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

// One non-empty tile in the sparse floor layout. type is WALL | DESK | ARCADE | FOCUS.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TileDto(int x, int y, String type, String meta)
{
    public TileDto(int x, int y, String type)
    {
        this(x, y, type, null);
    }
}
