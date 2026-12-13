package com.example.gamesaas.repository;

import com.example.gamesaas.model.User;
import com.example.gamesaas.model.UserInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserInventoryRepository extends JpaRepository<UserInventory, Long>
{
    List<UserInventory> findByOwnerOrderByCreatedAtDesc(User owner);

    Optional<UserInventory> findByIdAndOwner(Long id, User owner);
}
