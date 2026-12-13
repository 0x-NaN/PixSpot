package com.example.gamesaas.repository;

import com.example.gamesaas.model.Friendship;
import com.example.gamesaas.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FriendshipRepository extends JpaRepository<Friendship, Long>
{
    Optional<Friendship> findByRequesterAndAddressee(User requester, User addressee);

    @Query("SELECT f FROM Friendship f JOIN FETCH f.requester JOIN FETCH f.addressee WHERE f.requester = :user OR f.addressee = :user ORDER BY f.createdAt DESC")
    List<Friendship> findAllForUser(@Param("user") User user);

    @Query("SELECT count(f) > 0 FROM Friendship f WHERE f.status = com.example.gamesaas.model.FriendshipStatus.ACCEPTED AND ((f.requester = :a AND f.addressee = :b) OR (f.requester = :b AND f.addressee = :a))")
    boolean areFriends(@Param("a") User a, @Param("b") User b);
}
