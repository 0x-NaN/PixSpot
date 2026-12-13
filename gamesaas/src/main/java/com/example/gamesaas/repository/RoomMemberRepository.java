package com.example.gamesaas.repository;

import com.example.gamesaas.model.Room;
import com.example.gamesaas.model.RoomMember;
import com.example.gamesaas.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RoomMemberRepository extends JpaRepository<RoomMember, Long>
{
    boolean existsByRoomAndUser(Room room, User user);

    Optional<RoomMember> findByRoomAndUser(Room room, User user);
    Optional<RoomMember> findByRoomIdAndUserId(Long roomId, Long userId);
    boolean existsByRoomIdAndUserId(Long roomId, Long userId);


    long countByRoom(Room room);

    List<RoomMember> findByRoomOrderByJoinedAtAsc(Room room);

    void deleteByRoom(Room room);

    List<RoomMember> findByUserOrderByJoinedAtDesc(User user);
}
