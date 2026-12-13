package com.example.gamesaas.model;

import com.example.gamesaas.dto.TileDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

public enum FloorTemplate
{
    BLANK(
            "Blank Floor",
            "Empty 24x16 grid ready for custom walls, desks, and pods.",
            List.of()
    ),
    STARTUP_HUB(
            "Startup Hub",
            "Two desk pods, center partition with doorway, two Focus Pods, and an Arcade corner.",
            List.of(
                    new TileDto(5, 3, "DESK"),
                    new TileDto(6, 3, "DESK"),
                    new TileDto(5, 4, "DESK"),
                    new TileDto(6, 4, "DESK"),
                    new TileDto(16, 10, "DESK"),
                    new TileDto(17, 10, "DESK"),
                    new TileDto(16, 11, "DESK"),
                    new TileDto(17, 11, "DESK"),
                    new TileDto(11, 2, "WALL"),
                    new TileDto(11, 3, "WALL"),
                    new TileDto(11, 4, "WALL"),
                    new TileDto(11, 5, "WALL"),
                    new TileDto(11, 9, "WALL"),
                    new TileDto(11, 10, "WALL"),
                    new TileDto(11, 11, "WALL"),
                    new TileDto(11, 12, "WALL"),
                    new TileDto(11, 13, "WALL"),
                    new TileDto(14, 3, "FOCUS"),
                    new TileDto(14, 12, "FOCUS"),
                    new TileDto(20, 3, "ARCADE"),
                    new TileDto(21, 3, "ARCADE")
            )
    ),
    ARCADE_LOUNGE(
            "Arcade Lounge",
            "Four Arcade cabinets along the north wall with lounge desk clusters.",
            List.of(
                    new TileDto(6, 1, "ARCADE"),
                    new TileDto(9, 1, "ARCADE"),
                    new TileDto(14, 1, "ARCADE"),
                    new TileDto(17, 1, "ARCADE"),
                    new TileDto(5, 6, "DESK"),
                    new TileDto(6, 6, "DESK"),
                    new TileDto(11, 8, "DESK"),
                    new TileDto(12, 8, "DESK"),
                    new TileDto(17, 6, "DESK"),
                    new TileDto(18, 6, "DESK"),
                    new TileDto(3, 10, "WALL"),
                    new TileDto(4, 10, "WALL"),
                    new TileDto(19, 10, "WALL"),
                    new TileDto(20, 10, "WALL")
            )
    ),
    FOCUS_STUDIO(
            "Focus Studio",
            "Partitioned deep-work booths with Focus Pods and paired desks.",
            List.of(
                    new TileDto(6, 2, "WALL"),
                    new TileDto(7, 2, "WALL"),
                    new TileDto(8, 2, "WALL"),
                    new TileDto(6, 3, "WALL"),
                    new TileDto(6, 4, "WALL"),
                    new TileDto(7, 3, "FOCUS"),
                    new TileDto(8, 4, "DESK"),
                    new TileDto(15, 2, "WALL"),
                    new TileDto(16, 2, "WALL"),
                    new TileDto(17, 2, "WALL"),
                    new TileDto(17, 3, "WALL"),
                    new TileDto(17, 4, "WALL"),
                    new TileDto(16, 3, "FOCUS"),
                    new TileDto(15, 4, "DESK"),
                    new TileDto(6, 10, "WALL"),
                    new TileDto(6, 11, "WALL"),
                    new TileDto(6, 12, "WALL"),
                    new TileDto(7, 12, "WALL"),
                    new TileDto(8, 12, "WALL"),
                    new TileDto(7, 11, "FOCUS"),
                    new TileDto(8, 10, "DESK"),
                    new TileDto(17, 10, "WALL"),
                    new TileDto(17, 11, "WALL"),
                    new TileDto(17, 12, "WALL"),
                    new TileDto(15, 12, "WALL"),
                    new TileDto(16, 12, "WALL"),
                    new TileDto(16, 11, "FOCUS"),
                    new TileDto(15, 10, "DESK")
            )
    );

    private final String label;
    private final String description;
    private final List<TileDto> tiles;

    FloorTemplate(String label, String description, List<TileDto> tiles)
    {
        this.label=label;
        this.description=description;
        this.tiles=tiles;
    }

    public String getLabel()
    {
        return label;
    }

    public String getDescription()
    {
        return description;
    }

    public List<TileDto> toTiles()
    {
        return tiles;
    }

    public static FloorTemplate fromKey(String raw)
    {
        if (raw==null || raw.isBlank())
        {
            return BLANK;
        }
        String normalized=raw.trim().toUpperCase();
        for (FloorTemplate template:values())
        {
            if (template.name().equals(normalized))
            {
                return template;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown floor template: "+raw);
    }
}
