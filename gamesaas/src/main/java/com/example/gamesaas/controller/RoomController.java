package com.example.gamesaas.controller;

import com.example.gamesaas.dto.CreateRoomRequest;
import com.example.gamesaas.dto.FloorTemplateResponse;
import com.example.gamesaas.dto.JoinRoomRequest;
import com.example.gamesaas.dto.RecreateRoomRequest;
import com.example.gamesaas.dto.RoomMemberResponse;
import com.example.gamesaas.dto.RoomResponse;
import com.example.gamesaas.dto.UpdateLayoutRequest;
import com.example.gamesaas.dto.UpdateMemberRoleRequest;
import com.example.gamesaas.model.User;
import com.example.gamesaas.service.RoomService;
import com.example.gamesaas.service.RoomLightingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/rooms")
public class RoomController
{
    private final RoomService roomService;
    private final RoomLightingService lightingService;

    public RoomController(RoomService roomService, RoomLightingService lightingService)
    {
        this.roomService=roomService;
        this.lightingService=lightingService;
    }

    public record TimeZoneRequest(@NotBlank @Size(max=80) String timeZone) {}
    public record LightSwitchRequest(@NotNull Boolean on) {}
    public record TableItemsRequest(@NotNull @Size(max=8) List<@NotBlank @Size(max=40) String> items) {}
    public record DeskCustomizationRequest(@NotNull @Size(max=8) List<@NotBlank @Size(max=40) String> items,
                                           @Size(max=20) String nameplateTheme) {}

    @GetMapping("/{id}/lighting")
    public RoomLightingService.Lighting getLighting(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        return lightingService.get(id, user);
    }

    @PutMapping("/{id}/lighting/time-zone")
    public RoomLightingService.Lighting setLightingTimeZone(@PathVariable Long id, @Valid @RequestBody TimeZoneRequest request, @AuthenticationPrincipal User user)
    {
        return lightingService.setTimeZone(id, user, request.timeZone());
    }

    @PutMapping("/{id}/lighting/switch")
    public RoomLightingService.Lighting setLightSwitch(@PathVariable Long id, @Valid @RequestBody LightSwitchRequest request, @AuthenticationPrincipal User user)
    {
        return lightingService.setLights(id, user, request.on());
    }

    @GetMapping("/templates")
    public ResponseEntity<List<FloorTemplateResponse>> listTemplates()
    {
        return ResponseEntity.ok(roomService.listTemplates());
    }

    @PostMapping
    public ResponseEntity<RoomResponse> createRoom(@Valid @RequestBody CreateRoomRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.createRoom(request, user));
    }

    @PostMapping("/{id}/recreate")
    public ResponseEntity<RoomResponse> recreateRoom(@PathVariable Long id, @Valid @RequestBody RecreateRoomRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.recreateRoom(id, request, user));
    }

    @PostMapping("/join")
    public ResponseEntity<RoomResponse> joinRoom(@Valid @RequestBody JoinRoomRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.joinRoom(request, user));
    }

    @GetMapping("/me")
    public ResponseEntity<List<RoomResponse>> getMyRooms(@AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.getMyRooms(user));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RoomResponse> getRoom(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.getRoom(id, user));
    }

    @PatchMapping("/{id}/members/{userId}/role")
    public ResponseEntity<RoomResponse> updateMemberRole(@PathVariable Long id, @PathVariable Long userId, @Valid @RequestBody UpdateMemberRoleRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.updateMemberRole(id, userId, request.role(), user));
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<RoomMemberResponse>> listMembers(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.listMembers(id, user));
    }

    @PutMapping("/{id}/layout")
    public ResponseEntity<RoomResponse> updateLayout(@PathVariable Long id, @Valid @RequestBody UpdateLayoutRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.updateLayout(id, request.tiles(), user));
    }

    @PutMapping("/{id}/tiles/personal")
    public ResponseEntity<RoomResponse> updatePersonalTiles(@PathVariable Long id, @Valid @RequestBody UpdateLayoutRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.updatePersonalTiles(id, request.tiles(), user));
    }

    @PutMapping("/{id}/tables/{x}/{y}")
    public ResponseEntity<RoomResponse> updateTableItems(@PathVariable Long id, @PathVariable int x, @PathVariable int y, @Valid @RequestBody TableItemsRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.updateTableItems(id, x, y, request.items(), user));
    }

    @PutMapping("/{id}/desks/{x}/{y}")
    public ResponseEntity<RoomResponse> updateDeskCustomization(@PathVariable Long id, @PathVariable int x, @PathVariable int y, @Valid @RequestBody DeskCustomizationRequest request, @AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(roomService.updateDeskCustomization(id, x, y, request.items(), request.nameplateTheme(), user));
    }

    @DeleteMapping("/{id}/members/me")
    public ResponseEntity<Void> leaveRoom(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        roomService.leaveRoom(id, user);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteRoom(@PathVariable Long id, @AuthenticationPrincipal User user)
    {
        roomService.deleteRoom(id, user);
        return ResponseEntity.noContent().build();
    }
}
