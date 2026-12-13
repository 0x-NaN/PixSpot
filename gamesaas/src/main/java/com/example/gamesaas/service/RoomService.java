package com.example.gamesaas.service;

import com.example.gamesaas.dto.CreateRoomRequest;
import com.example.gamesaas.dto.FloorTemplateResponse;
import com.example.gamesaas.dto.JoinRoomRequest;
import com.example.gamesaas.dto.RecreateRoomRequest;
import com.example.gamesaas.dto.RoomMemberResponse;
import com.example.gamesaas.dto.RoomResponse;
import com.example.gamesaas.dto.SocketDtos;
import com.example.gamesaas.dto.SocketDtos.PlayerState;
import com.example.gamesaas.dto.TileDto;
import com.example.gamesaas.model.FloorTemplate;
import com.example.gamesaas.model.Room;
import com.example.gamesaas.model.RoomMember;
import com.example.gamesaas.model.RoomRole;
import com.example.gamesaas.model.RoomSize;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import com.example.gamesaas.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RoomService
{
    private static final String CODE_ALPHABET="ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH=6;
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final Set<String> ALLOWED_TILE_TYPES=Set.of("WALL", "DESK", "ARCADE", "FOCUS", "FURNITURE", "DECOR");
    private static final Set<String> TABLE_ITEMS=Set.of("desk_lamp", "candle", "matcha_latte", "bonsai_pot", "retro_handheld");
    private static final List<String> TABLE_ITEM_ORDER=List.of("desk_lamp", "candle", "matcha_latte", "bonsai_pot", "retro_handheld");
    private static final Set<String> NAMEPLATE_THEMES=Set.of("none", "amber", "mint", "violet", "rose");
    private static final Set<String> SEAT_PROPS=Set.of("office_chair", "sofa_2seat", "beanbag");
    public static final String DEMO_CODE="DEMO01";
    private static final String DEMO_LAYOUT=loadDemoLayout();

    private static String loadDemoLayout()
    {
        try (var input=new org.springframework.core.io.ClassPathResource("demo-layout.json").getInputStream())
        {
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
        }
        catch (java.io.IOException e)
        {
            throw new java.io.UncheckedIOException("Unable to load the demo floor layout", e);
        }
    }

    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper=new ObjectMapper();

    // roomId -> "x:y" tiles that block movement. Lazy-loaded once, refreshed on layout save,
    // so the move handler never queries Postgres per tick.
    private final Map<Long, Set<String>> blockedTilesCache=new ConcurrentHashMap<>();

    public RoomService(RoomRepository roomRepository, RoomMemberRepository roomMemberRepository, UserRepository userRepository, SimpMessagingTemplate messagingTemplate, RedissonClient redissonClient)
    {
        this.roomRepository=roomRepository;
        this.roomMemberRepository=roomMemberRepository;
        this.userRepository=userRepository;
        this.messagingTemplate=messagingTemplate;
        this.redissonClient=redissonClient;
    }

    @Transactional
    public RoomResponse getOrCreateDemoRoom()
    {
        Room room=roomRepository.findByCode(DEMO_CODE).orElseGet(this::createDemoRoom);
        return toResponse(room, "GUEST");
    }

    public Long getDemoRoomId()
    {
        return roomRepository.findByCode(DEMO_CODE).map(Room::getId).orElse(null);
    }

    private Room createDemoRoom()
    {
        User host=userRepository.findAll().stream().min(Comparator.comparing(User::getId)).orElseThrow(()->new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No host account available for the demo room"));

        Room room=new Room("Public Demo Office", DEMO_CODE, host, 30);
        room.setLayoutJson(DEMO_LAYOUT);
        return roomRepository.save(room);
    }

    private void rejectGuest(User user, String action)
    {
        if ("GUEST".equals(user.getRole()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Guests cannot "+action);
        }
    }

    public List<FloorTemplateResponse> listTemplates()
    {
        List<FloorTemplateResponse> list=new ArrayList<>();
        for (FloorTemplate template:FloorTemplate.values())
        {
            list.add(new FloorTemplateResponse(template.name(), template.getLabel(), template.getDescription(), template.toTiles()));
        }
        return list;
    }

    @Transactional
    public RoomResponse createRoom(CreateRoomRequest request, User host)
    {
        rejectGuest(host, "create rooms");
        RoomSize tier=RoomSize.fromKey(request.size());
        int maxMembers=resolveMaxMembers(request.maxMembers(), tier);
        String code=generateUniqueCode();
        FloorTemplate template=FloorTemplate.fromKey(request.template());
        List<TileDto> initialTiles=template.toTiles();
        validateTilesInBounds(initialTiles, tier.gridWidth(), tier.gridHeight());

        Room room=new Room(request.name().trim(), code, host, maxMembers);
        room.setGridWidth(tier.gridWidth());
        room.setGridHeight(tier.gridHeight());
        room.setLayoutJson(serializeTiles(initialTiles));
        room=roomRepository.save(room);
        roomMemberRepository.save(new RoomMember(room, host, RoomRole.OWNER));
        blockedTilesCache.put(room.getId(), blockedFromTiles(initialTiles));

        return toResponse(room, RoomRole.OWNER);
    }

    @Transactional
    public RoomResponse recreateRoom(Long sourceRoomId, RecreateRoomRequest request, User requester)
    {
        rejectGuest(requester, "recreate rooms");
        Room source=roomRepository.findById(sourceRoomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        if (!roomMemberRepository.existsByRoomAndUser(source, requester))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room");
        }

        RoomSize tier=(request.size()!=null && !request.size().isBlank())
                ? RoomSize.fromKey(request.size())
                : inferRoomSize(source);
        int maxMembers=resolveMaxMembers(request.maxMembers(), tier);
        List<TileDto> sourceTiles=parseTilesFromJson(source.getLayoutJson());
        validateTilesInBounds(sourceTiles, tier.gridWidth(), tier.gridHeight());

        Room cloned=new Room(request.name().trim(), generateUniqueCode(), requester, maxMembers);
        cloned.setGridWidth(tier.gridWidth());
        cloned.setGridHeight(tier.gridHeight());
        cloned.setLayoutJson(source.getLayoutJson());
        cloned=roomRepository.save(cloned);
        roomMemberRepository.save(new RoomMember(cloned, requester, RoomRole.OWNER));
        blockedTilesCache.put(cloned.getId(), blockedFromTiles(sourceTiles));

        return toResponse(cloned, RoomRole.OWNER);
    }

    private RoomSize inferRoomSize(Room source)
    {
        if (source.getGridWidth()>=RoomSize.HALL.gridWidth() || source.getGridHeight()>=RoomSize.HALL.gridHeight())
        {
            return RoomSize.HALL;
        }
        return RoomSize.COZY;
    }

    private int resolveMaxMembers(Integer requested, RoomSize tier)
    {
        int resolved=requested!=null ? requested : tier.defaultMaxMembers();
        if (resolved<2 || resolved>tier.maxMembers())
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "maxMembers for "+tier.name()+" must be between 2 and "+tier.maxMembers());
        }
        return resolved;
    }

    private void validateTilesInBounds(List<TileDto> tiles, int gridWidth, int gridHeight)
    {
        for (TileDto tile:tiles)
        {
            if (tile!=null && (tile.x()<0 || tile.x()>=gridWidth || tile.y()<0 || tile.y()>=gridHeight))
            {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tile ("+tile.x()+","+tile.y()+") exceeds "+gridWidth+"x"+gridHeight+" grid");
            }
        }
    }

    private List<TileDto> parseTilesFromJson(String layoutJson)
    {
        if (layoutJson==null || layoutJson.isBlank())
        {
            return List.of();
        }
        try
        {
            return objectMapper.readValue(layoutJson, new TypeReference<List<TileDto>>()
            {});
        }
        catch (Exception e)
        {
            return List.of();
        }
    }

    @Transactional
    public RoomResponse joinRoom(JoinRoomRequest request, User user)
    {
        rejectGuest(user, "join rooms by invite code");
        Room room=roomRepository.findByCode(normalizeCode(request.code())).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        if (DEMO_CODE.equals(room.getCode()))
        {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found");
        }

        if (roomMemberRepository.existsByRoomAndUser(room, user))
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already a member of this room");
        }

        if (roomMemberRepository.countByRoom(room)>=room.getMaxMembers())
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room is full");
        }

        roomMemberRepository.save(new RoomMember(room, user, RoomRole.MEMBER));

        return toResponse(room, RoomRole.MEMBER);
    }

    @Transactional(readOnly=true)
    public RoomResponse getRoom(Long id, User user)
    {
        rejectGuest(user, "view private room details");
        Room room=roomRepository.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RoomMember member=roomMemberRepository.findByRoomAndUser(room, user).orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        return toResponse(room, member.getRole());
    }

    @Transactional(readOnly=true)
    public List<RoomResponse> getMyRooms(User user)
    {
        if ("GUEST".equals(user.getRole()))
        {
            return List.of();
        }
        return roomMemberRepository.findByUserOrderByJoinedAtDesc(user).stream().map(member->toResponse(member.getRoom(), member.getRole())).toList();
    }

    @Transactional
    public void leaveRoom(Long roomId, User user)
    {
        rejectGuest(user, "leave rooms");
        RoomMember member=roomMemberRepository.findByRoomIdAndUserId(roomId, user.getId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "You are not a member of this room"));

        RoomRole role=member.getRole();
        if (role==RoomRole.OWNER || "HOST".equals(role.name()))
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Host cannot leave; delete the room instead");
        }

        roomMemberRepository.delete(member);

        RMap<String, PlayerState> players=redissonClient.getMap("room:"+roomId+":players");
        Object removed=players.remove(String.valueOf(user.getId()));
        PlayerState actor=SocketDtos.toPlayerState(removed);
        if (actor!=null)
        {
            messagingTemplate.convertAndSend("/topic/room."+roomId, new SocketDtos.RoomEvent("LEFT", actor, SocketDtos.snapshot(players.readAllValues())));
        }
    }

    @Transactional
    public void deleteRoom(Long roomId, User user)
    {
        rejectGuest(user, "delete rooms");
        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RoomMember member=roomMemberRepository.findByRoomAndUser(room, user).orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        RoomRole role=member.getRole();
        if (role!=RoomRole.OWNER && !"HOST".equals(role.name()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the room host can delete this room");
        }

        messagingTemplate.convertAndSend("/topic/room."+roomId, new SocketDtos.RoomEvent("CLOSED", null, List.of()));

        // Children first: room_members.room_id has an FK to rooms(id).
        roomMemberRepository.deleteByRoom(room);
        roomRepository.delete(room);

        redissonClient.getMap("room:"+roomId+":players").delete();
        redissonClient.getKeys().deleteByPattern("room:"+roomId+":arcade*");
        blockedTilesCache.remove(roomId);
    }

    @Transactional(readOnly=true)
    public List<RoomMemberResponse> listMembers(Long roomId, User requester)
    {
        rejectGuest(requester, "view member lists");
        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        if (!roomMemberRepository.existsByRoomAndUser(room, requester))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room");
        }

        return toMemberResponses(room);
    }

    @Transactional
    public RoomResponse updateMemberRole(Long roomId, Long targetUserId, RoomRole newRole, User requester)
    {
        rejectGuest(requester, "change roles");

        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RoomMember requesterMember=roomMemberRepository.findByRoomAndUser(room, requester).orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        if (requesterMember.getRole()!=RoomRole.OWNER)
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the room owner can update roles");
        }

        if (newRole==RoomRole.OWNER)
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot assign OWNER role");
        }

        RoomMember targetMember=roomMemberRepository.findByRoomIdAndUserId(roomId, targetUserId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Target member not found in this room"));

        if (targetMember.getRole()==RoomRole.OWNER)
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot change the owner's role");
        }

        targetMember.setRole(newRole);
        roomMemberRepository.save(targetMember);

        // Live member list so a promoted member's editor unlocks without a refresh.
        messagingTemplate.convertAndSend("/topic/room."+roomId+".members", toMemberResponses(room));

        return toResponse(room, requesterMember.getRole());
    }

    @Transactional
    public RoomResponse updateLayout(Long roomId, List<TileDto> tiles, User requester)
    {
        rejectGuest(requester, "edit layouts");

        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RoomMember member=roomMemberRepository.findByRoomAndUser(room, requester).orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        if (member.getRole()!=RoomRole.OWNER && member.getRole()!=RoomRole.MANAGER)
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only hosts or managers can edit the floor plan");
        }

        if (tiles==null)
        {
            tiles=List.of();
        }

        // Validate + dedupe by (x,y); last write for a coordinate wins.
        Map<String, TileDto> deduped=new LinkedHashMap<>();
        for (TileDto tile:tiles)
        {
            if (tile==null)
            {
                continue;
            }
            if (tile.x()<0 || tile.x()>=room.getGridWidth() || tile.y()<0 || tile.y()>=room.getGridHeight())
            {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tile ("+tile.x()+","+tile.y()+") is outside the room grid");
            }
            String type=tile.type()==null ? "" : tile.type().trim().toUpperCase();
            if (!ALLOWED_TILE_TYPES.contains(type))
            {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid tile type: "+tile.type());
            }
            String meta=(tile.meta()!=null && !tile.meta().isBlank()) ? tile.meta().trim():null;
            deduped.put(tile.x()+":"+tile.y(), new TileDto(tile.x(), tile.y(), type, meta));
        }
        List<TileDto> clean=new ArrayList<>(deduped.values());
        String json=serializeTiles(clean);

        room.setLayoutJson(json);
        roomRepository.save(room);
        blockedTilesCache.put(roomId, blockedFromTiles(clean));

        messagingTemplate.convertAndSend("/topic/room."+roomId+".layout", new SocketDtos.LayoutEvent(json, requester.getUsername()));

        return toResponse(room, member.getRole());
    }

    @Transactional
    public RoomResponse updatePersonalTiles(Long roomId, List<TileDto> tiles, User requester)
    {
        rejectGuest(requester, "place personal items");
        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        RoomMember member=roomMemberRepository.findByRoomAndUser(room, requester).orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        List<TileDto> current=parseTilesFromJson(room.getLayoutJson());
        List<TileDto> myDesks=current.stream()
                .filter(t->t!=null && requester.getUsername().equalsIgnoreCase(assignedDeskUser(t.meta())))
                .toList();

        boolean privileged=member.getRole()==RoomRole.OWNER || member.getRole()==RoomRole.MANAGER;
        if (!privileged && myDesks.isEmpty())
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have an assigned desk in this room");
        }

        Map<String, TileDto> merged=new LinkedHashMap<>();
        for (TileDto t:current)
        {
            if (t!=null)
            {
                merged.put(t.x()+":"+t.y(), t);
            }
        }

        if (tiles!=null)
        {
            for (TileDto tile:tiles)
            {
                if (tile==null)
                {
                    continue;
                }
                if (tile.x()<0 || tile.x()>=room.getGridWidth() || tile.y()<0 || tile.y()>=room.getGridHeight())
                {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tile ("+tile.x()+","+tile.y()+") is outside the room grid");
                }
                if (!privileged)
                {
                    boolean nearDesk=myDesks.stream().anyMatch(d->Math.abs(d.x()-tile.x())<=1 && Math.abs(d.y()-tile.y())<=1);
                    if (!nearDesk)
                    {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You may only customize within 1 tile of your assigned desk");
                    }
                }

                String key=tile.x()+":"+tile.y();
                TileDto existing=merged.get(key);
                if (existing!=null && !"DECOR".equalsIgnoreCase(existing.type()))
                {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot overwrite non-decor tile at ("+tile.x()+","+tile.y()+")");
                }

                String type=tile.type()==null ? "" : tile.type().trim().toUpperCase();
                if ("ERASE".equals(type))
                {
                    merged.remove(key);
                    continue;
                }
                if (!"DECOR".equals(type))
                {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Personal tiles must be DECOR or ERASE");
                }
                String meta=(tile.meta()!=null && !tile.meta().isBlank()) ? tile.meta().trim():null;
                merged.put(key, new TileDto(tile.x(), tile.y(), "DECOR", meta));
            }
        }

        List<TileDto> clean=new ArrayList<>(merged.values());
        String json=serializeTiles(clean);
        room.setLayoutJson(json);
        roomRepository.save(room);
        blockedTilesCache.put(roomId, blockedFromTiles(clean));
        messagingTemplate.convertAndSend("/topic/room."+roomId+".layout", new SocketDtos.LayoutEvent(json, requester.getUsername()));

        return toResponse(room, member.getRole());
    }

    @Transactional
    public RoomResponse updateTableItems(Long roomId, int x, int y, List<String> requestedItems, User requester)
    {
        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        boolean guest="GUEST".equals(requester.getRole());
        RoomMember member=null;

        if (guest)
        {
            if (!DEMO_CODE.equals(room.getCode()))
            {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Guests cannot change this room");
            }
        }
        else
        {
            member=roomMemberRepository.findByRoomAndUser(room, requester)
                    .orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));
        }

        RMap<String, PlayerState> players=redissonClient.getMap("room:"+roomId+":players");
        PlayerState player=SocketDtos.toPlayerState(players.get(String.valueOf(requester.getId())));
        if (player==null)
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join the room before using the table");
        }
        if (Math.abs((long)player.x()-x)+Math.abs((long)player.y()-y)!=1)
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Stand next to the table to change it");
        }

        List<TileDto> current=parseTilesFromJson(room.getLayoutJson());
        Map<String, TileDto> merged=new LinkedHashMap<>();
        for (TileDto tile:current)
        {
            if (tile!=null)
            {
                merged.put(tile.x()+":"+tile.y(), tile);
            }
        }

        String key=x+":"+y;
        TileDto table=merged.get(key);
        if (table==null || !"DESK".equalsIgnoreCase(table.type()) || !isTableMeta(table.meta()))
        {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No hub table at ("+x+","+y+")");
        }

        List<String> clean=new ArrayList<>();
        if (requestedItems!=null)
        {
            for (String raw:requestedItems)
            {
                String item=raw==null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
                if (!TABLE_ITEMS.contains(item))
                {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported table item: "+raw);
                }
                if (!clean.contains(item))
                {
                    clean.add(item);
                }
            }
        }
        clean.sort(Comparator.comparingInt(TABLE_ITEM_ORDER::indexOf));
        merged.put(key, new TileDto(x, y, "DESK", withTableItems(table.meta(), clean)));

        List<TileDto> next=new ArrayList<>(merged.values());
        String json=serializeTiles(next);
        room.setLayoutJson(json);
        roomRepository.save(room);
        blockedTilesCache.put(roomId, blockedFromTiles(next));
        messagingTemplate.convertAndSend("/topic/room."+roomId+".layout", new SocketDtos.LayoutEvent(json, requester.getUsername()));

        return toResponse(room, guest ? "GUEST" : member.getRole().name());
    }

    @Transactional
    public RoomResponse updateDeskCustomization(Long roomId, int x, int y, List<String> requestedItems, String nameplateTheme, User requester)
    {
        rejectGuest(requester, "customize desks");
        Room room=roomRepository.findById(roomId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        RoomMember member=roomMemberRepository.findByRoomAndUser(room, requester)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this room"));

        List<TileDto> current=parseTilesFromJson(room.getLayoutJson());
        TileDto desk=current.stream()
                .filter(tile->tile!=null && tile.x()==x && tile.y()==y)
                .findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "No desk at ("+x+","+y+")"));
        if (!"DESK".equalsIgnoreCase(desk.type()))
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That tile is not a desk");
        }
        String assigned=assignedDeskUser(desk.meta());
        if (assigned==null || !assigned.equalsIgnoreCase(requester.getUsername()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This desk is not assigned to you");
        }

        List<String> clean=new ArrayList<>();
        if (requestedItems!=null)
        {
            for (String raw:requestedItems)
            {
                String item=raw==null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
                if (!TABLE_ITEMS.contains(item))
                {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported desk accessory: "+raw);
                }
                if (!clean.contains(item))
                {
                    clean.add(item);
                }
            }
        }
        clean.sort(Comparator.comparingInt(TABLE_ITEM_ORDER::indexOf));

        String theme=nameplateTheme==null ? "none" : nameplateTheme.trim().toLowerCase(java.util.Locale.ROOT);
        if (!NAMEPLATE_THEMES.contains(theme))
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported nameplate theme: "+nameplateTheme);
        }

        Map<String, TileDto> merged=new LinkedHashMap<>();
        for (TileDto tile:current)
        {
            if (tile!=null)
            {
                merged.put(tile.x()+":"+tile.y(), tile);
            }
        }
        merged.put(x+":"+y, new TileDto(x, y, "DESK", composeDeskMeta(desk.meta(), clean, theme)));

        List<TileDto> next=new ArrayList<>(merged.values());
        String json=serializeTiles(next);
        room.setLayoutJson(json);
        roomRepository.save(room);
        blockedTilesCache.put(roomId, blockedFromTiles(next));
        messagingTemplate.convertAndSend("/topic/room."+roomId+".layout", new SocketDtos.LayoutEvent(json, requester.getUsername()));

        return toResponse(room, member.getRole());
    }

    private String serializeTiles(List<TileDto> tiles)
    {
        try
        {
            return objectMapper.writeValueAsString(tiles==null ? List.of():tiles);
        }
        catch (JsonProcessingException e)
        {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not serialize layout");
        }
    }

    // Called from the move handler; never hits Postgres after the first call per room.
    public boolean isBlocked(Long roomId, int x, int y)
    {
        Set<String> blocked=blockedTilesCache.computeIfAbsent(roomId, this::loadBlockedTiles);
        return blocked.contains(x+":"+y);
    }

    private Set<String> loadBlockedTiles(Long roomId)
    {
        Room room=roomRepository.findById(roomId).orElse(null);
        if (room==null)
        {
            return Set.of();
        }
        return blockedFromTiles(parseTilesFromJson(room.getLayoutJson()));
    }

    private Set<String> blockedFromTiles(List<TileDto> tiles)
    {
        Set<String> blocked=new HashSet<>();
        for (TileDto tile:tiles)
        {
            if (tile!=null && ("WALL".equalsIgnoreCase(tile.type()) || "DESK".equalsIgnoreCase(tile.type()) || "FURNITURE".equalsIgnoreCase(tile.type())
                    || ("DECOR".equalsIgnoreCase(tile.type()) && SOLID_DECOR.contains(normalizedMeta(tile)))))
            {
                blocked.add(tile.x()+":"+tile.y());
            }
        }
        return blocked;
    }

    private static final Set<String> SOLID_DECOR=Set.of("bonsai_pot", "monstera_plant", "candle", "desk_lamp", "floor_lamp");

    private static String normalizedMeta(TileDto tile)
    {
        return tile.meta()==null ? "" : tile.meta().trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static List<String> metaSegments(String meta)
    {
        if (meta==null || meta.isBlank())
        {
            return List.of();
        }
        return java.util.Arrays.stream(meta.split("\\|"))
                .map(String::trim)
                .filter(segment->!segment.isEmpty())
                .toList();
    }

    private static boolean isTableMeta(String meta)
    {
        return metaSegments(meta).stream()
                .map(segment->segment.toLowerCase(java.util.Locale.ROOT))
                .anyMatch(segment->"table".equals(segment) || segment.startsWith("table:"));
    }

    private static String assignedDeskUser(String meta)
    {
        for (String segment:metaSegments(meta))
        {
            if (segment.regionMatches(true, 0, "desk:", 0, 5))
            {
                String username=segment.substring(5).trim();
                if (!username.isEmpty())
                {
                    return username;
                }
            }
        }
        return null;
    }

    private static String tableMeta(List<String> items)
    {
        return items.isEmpty() ? "table" : "table:"+String.join(",", items);
    }

    private static String withTableItems(String meta, List<String> items)
    {
        List<String> parts=new ArrayList<>();
        for (String segment:metaSegments(meta))
        {
            String value=segment.toLowerCase(java.util.Locale.ROOT);
            if (!("table".equals(value) || value.startsWith("table:")))
            {
                parts.add(segment);
            }
        }
        parts.add(tableMeta(items));
        return String.join("|", parts);
    }

    private static String composeDeskMeta(String meta, List<String> items, String theme)
    {
        List<String> parts=new ArrayList<>();
        String assigned=assignedDeskUser(meta);
        if (assigned!=null)
        {
            parts.add("desk:"+assigned);
        }
        if (!items.isEmpty())
        {
            parts.add(tableMeta(items));
        }
        if (theme!=null && !"none".equals(theme))
        {
            parts.add("plate:"+theme);
        }
        return String.join("|", parts);
    }

    public boolean isSeat(Room room, int x, int y)
    {
        return parseTilesFromJson(room.getLayoutJson()).stream().anyMatch(tile -> tile!=null &&
                tile.x()==x && tile.y()==y && "FURNITURE".equalsIgnoreCase(tile.type()) && SEAT_PROPS.contains(normalizedMeta(tile)));
    }

    private List<RoomMemberResponse> toMemberResponses(Room room)
    {
        return roomMemberRepository.findByRoomOrderByJoinedAtAsc(room).stream().map(member->new RoomMemberResponse(member.getUser().getId(), member.getUser().getUsername(), member.getRole().name())).toList();
    }

    private RoomResponse toResponse(Room room, RoomRole callerRole)
    {
        return toResponse(room, callerRole==null ? null : callerRole.name());
    }

    private RoomResponse toResponse(Room room, String callerRole)
    {
        long memberCount=roomMemberRepository.countByRoom(room);
        // Never expose the public demo room's internal lookup code to clients.
        String exposedCode=DEMO_CODE.equals(room.getCode()) ? null : room.getCode();
        return new RoomResponse(
                room.getId(),
                room.getName(),
                exposedCode,
                room.getMaxMembers(),
                memberCount,
                room.getGridWidth(),
                room.getGridHeight(),
                room.getLayoutJson(),
                callerRole
        );
    }

    private String normalizeCode(String code)
    {
        return code.trim().toUpperCase();
    }

    private String generateUniqueCode()
    {
        for (int attempt=0; attempt<20; attempt++)
        {
            String code=randomCode();
            if (!roomRepository.existsByCode(code))
            {
                return code;
            }
        }
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not generate room code");//so after 20 attempts at generating random code if we fail to get a unique one...we've basically hit uh...wait like seriously how do we run out of codes?
    }

    private String randomCode()
    {
        StringBuilder builder=new StringBuilder(CODE_LENGTH);
        for (int i=0; i<CODE_LENGTH; i++)
        {
            builder.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));//so randomizer for room code based on the alphabet set we provided
        }
        return builder.toString();
    }
}
