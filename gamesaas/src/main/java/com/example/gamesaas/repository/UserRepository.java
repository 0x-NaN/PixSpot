package com.example.gamesaas.repository;

import com.example.gamesaas.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

// @Repository marks this interface as a Spring Bean for the data access layer.
// It's technically optional here because JpaRepository already implies it,
// but adding it makes the intent explicitly clear to other developers.
@Repository
public interface UserRepository extends JpaRepository<User, Long>//Jparepository is the interface
{
    // By extending JpaRepository<User, Long>, Spring automatically generates
    // the implementation class at runtime. You instantly get these methods for free:
    // - save(User user) -> INSERT or UPDATE
    // - findById(Long id) -> SELECT * FROM users WHERE id = ?
    // - findAll() -> SELECT * FROM users
    // - count() -> SELECT COUNT(*) FROM users
    // - delete(User user) -> DELETE FROM users WHERE id = ?
    // We will add custom queries (like findByUsername) in the next steps.

    boolean existsByUsername(String username);
    Optional<User> findByUsername(String username);
    // searching up a user based on username, but in case they return null, can't throw error 
    // so just keeping Optional wrapper, allows AuthService to give a custom exception with proper HTTP code
}