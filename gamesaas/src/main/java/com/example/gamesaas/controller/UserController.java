package com.example.gamesaas.controller;

import com.example.gamesaas.dto.UserResponse;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/users")
public class UserController
{
    private final UserRepository users;

    public UserController(UserRepository users)
    {
        this.users=users;
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(@AuthenticationPrincipal User user)
    {
        return ResponseEntity.ok(UserResponse.from(user));
    }

    public record AvatarRequest(@NotNull @Pattern(regexp="(blue|mint|rose|amber|violet)-(none|glasses|headphones)") String style) {}

    @PutMapping("/me/avatar")
    public UserResponse saveAvatar(@AuthenticationPrincipal User user, @Valid @RequestBody AvatarRequest request)
    {
        if ("GUEST".equals(user.getRole())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        User account=users.findById(user.getId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        account.setAvatarStyle(request.style());
        return UserResponse.from(users.save(account));
    }
}
