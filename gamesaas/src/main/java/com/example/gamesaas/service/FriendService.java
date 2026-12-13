package com.example.gamesaas.service;

import com.example.gamesaas.dto.FriendDtos.FriendResponse;
import com.example.gamesaas.dto.FriendDtos.InventoryItemResponse;
import com.example.gamesaas.dto.SocketDtos.FriendEvent;
import com.example.gamesaas.dto.TileDto;
import com.example.gamesaas.model.Friendship;
import com.example.gamesaas.model.FriendshipStatus;
import com.example.gamesaas.model.User;
import com.example.gamesaas.model.UserInventory;
import com.example.gamesaas.repository.FriendshipRepository;
import com.example.gamesaas.repository.UserInventoryRepository;
import com.example.gamesaas.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class FriendService
{
    public static final Set<String> GOODIE_KEYS=Set.of(
            "matcha_latte",
            "bonsai_pot",
            "pixel_trophy",
            "retro_handheld",
            "desk_lamp"
    );

    private final FriendshipRepository friendshipRepository;
    private final UserInventoryRepository inventoryRepository;
    private final UserRepository userRepository;
    private final RoomService roomService;
    private final SimpMessagingTemplate messagingTemplate;

    public FriendService(
            FriendshipRepository friendshipRepository,
            UserInventoryRepository inventoryRepository,
            UserRepository userRepository,
            RoomService roomService,
            SimpMessagingTemplate messagingTemplate
    )
    {
        this.friendshipRepository=friendshipRepository;
        this.inventoryRepository=inventoryRepository;
        this.userRepository=userRepository;
        this.roomService=roomService;
        this.messagingTemplate=messagingTemplate;
    }

    private void rejectGuest(User user)
    {
        if (user==null || "GUEST".equals(user.getRole()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Guests cannot use friends or gifting");
        }
    }

    @Transactional(readOnly=true)
    public List<FriendResponse> listFriends(User me)
    {
        rejectGuest(me);
        return friendshipRepository.findAllForUser(me).stream().map(f->
        {
            boolean incoming=f.getAddressee().getId().equals(me.getId());
            User other=incoming ? f.getRequester():f.getAddressee();
            return new FriendResponse(f.getId(), other.getId(), other.getUsername(), f.getStatus().name(), incoming);
        }).toList();
    }

    @Transactional
    public FriendResponse sendRequest(String targetUsername, User me)
    {
        rejectGuest(me);
        String clean=targetUsername==null ? "" : targetUsername.trim();
        User target=userRepository.findByUsername(clean)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        if (target.getId().equals(me.getId()))
        {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot add yourself as a friend");
        }

        Optional<Friendship> existing=friendshipRepository.findByRequesterAndAddressee(me, target);
        if (existing.isPresent())
        {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Friend request already exists");
        }

        Optional<Friendship> reverse=friendshipRepository.findByRequesterAndAddressee(target, me);
        if (reverse.isPresent())
        {
            Friendship f=reverse.get();
            if (f.getStatus()==FriendshipStatus.ACCEPTED)
            {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Already friends");
            }
            f.setStatus(FriendshipStatus.ACCEPTED);
            f=friendshipRepository.save(f);
            notifyFriend(target.getUsername(), new FriendEvent("FRIEND_ACCEPTED", me.getUsername(), target.getUsername(), null, null, null, System.currentTimeMillis()));
            return new FriendResponse(f.getId(), target.getId(), target.getUsername(), f.getStatus().name(), false);
        }

        Friendship saved=friendshipRepository.save(new Friendship(me, target, FriendshipStatus.PENDING));
        notifyFriend(target.getUsername(), new FriendEvent("FRIEND_REQUEST", me.getUsername(), target.getUsername(), null, null, null, System.currentTimeMillis()));
        return new FriendResponse(saved.getId(), target.getId(), target.getUsername(), saved.getStatus().name(), false);
    }

    @Transactional
    public FriendResponse acceptRequest(Long friendshipId, User me)
    {
        rejectGuest(me);
        Friendship f=friendshipRepository.findById(friendshipId)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Friend request not found"));

        if (!f.getAddressee().getId().equals(me.getId()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the recipient can accept");
        }

        f.setStatus(FriendshipStatus.ACCEPTED);
        f=friendshipRepository.save(f);
        notifyFriend(f.getRequester().getUsername(), new FriendEvent("FRIEND_ACCEPTED", me.getUsername(), f.getRequester().getUsername(), null, null, null, System.currentTimeMillis()));
        return new FriendResponse(f.getId(), f.getRequester().getId(), f.getRequester().getUsername(), f.getStatus().name(), true);
    }

    @Transactional
    public void removeOrDecline(Long friendshipId, User me)
    {
        rejectGuest(me);
        Friendship f=friendshipRepository.findById(friendshipId)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Friendship not found"));

        if (!f.getRequester().getId().equals(me.getId()) && !f.getAddressee().getId().equals(me.getId()))
        {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your friendship");
        }
        friendshipRepository.delete(f);
    }

    @Transactional(readOnly=true)
    public void sendFriendChat(String toUsername, String content, User sender)
    {
        if (sender==null || "GUEST".equals(sender.getRole()))
        {
            return;
        }
        String cleanTarget=toUsername==null ? "" : toUsername.trim();
        String cleanContent=content==null ? "" : content.trim();
        if (cleanTarget.isEmpty() || cleanContent.isEmpty())
        {
            return;
        }
        if (cleanContent.length()>300)
        {
            cleanContent=cleanContent.substring(0, 300);
        }
        cleanContent=cleanContent.replace("<", "&lt;").replace(">", "&gt;");

        User target=userRepository.findByUsername(cleanTarget).orElse(null);
        if (target==null || !friendshipRepository.areFriends(sender, target))
        {
            return;
        }

        FriendEvent event=new FriendEvent("CHAT", sender.getUsername(), target.getUsername(), cleanContent, null, null, System.currentTimeMillis());
        notifyFriend(target.getUsername(), event);
        if (!target.getUsername().equals(sender.getUsername()))
        {
            notifyFriend(sender.getUsername(), event);
        }
    }

    @Transactional
    public void sendGift(String toUsername, String itemKey, String message, User sender)
    {
        if (sender==null || "GUEST".equals(sender.getRole()))
        {
            return;
        }
        String cleanTarget=toUsername==null ? "" : toUsername.trim();
        String cleanKey=itemKey==null ? "" : itemKey.trim().toLowerCase();
        if (!GOODIE_KEYS.contains(cleanKey))
        {
            return;
        }

        User target=userRepository.findByUsername(cleanTarget).orElse(null);
        if (target==null || !friendshipRepository.areFriends(sender, target))
        {
            return;
        }

        UserInventory saved=inventoryRepository.save(new UserInventory(target, cleanKey, sender.getUsername()));
        String cleanMsg=message==null ? "" : message.trim().replace("<", "&lt;").replace(">", "&gt;");
        if (cleanMsg.length()>140)
        {
            cleanMsg=cleanMsg.substring(0, 140);
        }

        FriendEvent event=new FriendEvent("GIFT_RECEIVED", sender.getUsername(), target.getUsername(), cleanMsg, cleanKey, saved.getId(), System.currentTimeMillis());
        notifyFriend(target.getUsername(), event);
        if (!target.getUsername().equals(sender.getUsername()))
        {
            notifyFriend(sender.getUsername(), event);
        }
    }

    @Transactional(readOnly=true)
    public List<InventoryItemResponse> listInventory(User me)
    {
        rejectGuest(me);
        return inventoryRepository.findByOwnerOrderByCreatedAtDesc(me).stream()
                .map(i->new InventoryItemResponse(i.getId(), i.getItemKey(), i.getGiftedByUsername(), i.getPlacedRoomId(), i.getCreatedAt()))
                .toList();
    }

    @Transactional
    public InventoryItemResponse placeInventoryItem(Long itemId, Long roomId, int x, int y, User me)
    {
        rejectGuest(me);
        UserInventory item=inventoryRepository.findByIdAndOwner(itemId, me)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory item not found"));

        roomService.updatePersonalTiles(roomId, List.of(new TileDto(x, y, "DECOR", item.getItemKey())), me);
        item.setPlacedRoomId(roomId);
        item=inventoryRepository.save(item);
        return new InventoryItemResponse(item.getId(), item.getItemKey(), item.getGiftedByUsername(), item.getPlacedRoomId(), item.getCreatedAt());
    }

    private void notifyFriend(String username, FriendEvent event)
    {
        messagingTemplate.convertAndSendToUser(username, "/queue/friends", event);
    }
}
