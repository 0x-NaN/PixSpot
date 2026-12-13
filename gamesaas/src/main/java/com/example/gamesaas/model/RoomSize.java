package com.example.gamesaas.model;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public enum RoomSize
{
    COZY(24, 16, 6, "Cozy Room (24\u00d716, up to 6)"),
    HALL(32, 22, 15, "Team Hall (32\u00d722, up to 15)");

    private final int gridWidth;
    private final int gridHeight;
    private final int maxMembers;
    private final String label;

    RoomSize(int gridWidth, int gridHeight, int maxMembers, String label)
    {
        this.gridWidth=gridWidth;
        this.gridHeight=gridHeight;
        this.maxMembers=maxMembers;
        this.label=label;
    }

    public int gridWidth()
    {
        return gridWidth;
    }

    public int gridHeight()
    {
        return gridHeight;
    }

    public int maxMembers()
    {
        return maxMembers;
    }

    public int defaultMaxMembers()
    {
        return maxMembers;
    }

    public String label()
    {
        return label;
    }

    public static RoomSize fromKey(String raw)
    {
        if (raw==null || raw.isBlank())
        {
            return COZY;
        }
        String normalized=raw.trim().toUpperCase();
        for (RoomSize size:values())
        {
            if (size.name().equals(normalized))
            {
                return size;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown room size tier: "+raw);
    }
}
