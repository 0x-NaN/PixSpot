package com.example.gamesaas.service;

import com.example.gamesaas.dto.AuthResponse;
import com.example.gamesaas.dto.GuestAuthResponse;
import com.example.gamesaas.dto.LoginRequest;
import com.example.gamesaas.dto.RegisterRequest;
import com.example.gamesaas.dto.UserResponse;
import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.UserRepository;
import com.example.gamesaas.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.ThreadLocalRandom;

@Service
public class AuthService
{
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RoomService roomService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService, RoomService roomService)
    {
        this.userRepository=userRepository;
        this.passwordEncoder=passwordEncoder;
        this.jwtService=jwtService;
        this.roomService=roomService;
    }

    public UserResponse register(RegisterRequest request)
    {
        if (userRepository.existsByUsername(request.username()))
        {throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");}

        User saved=userRepository.save(new User(request.username(), passwordEncoder.encode(request.password())));
        return UserResponse.from(saved);
    }

    public AuthResponse login(LoginRequest request)
    {
        User user=userRepository.findByUsername(request.username()).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash()))
        {throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");}

        String token=jwtService.generateToken(user);
        return new AuthResponse(token, UserResponse.from(user));
    }

    public GuestAuthResponse loginAsGuest()
    {
        String username="Guest_"+ThreadLocalRandom.current().nextInt(1000, 10000);
        long guestId=-ThreadLocalRandom.current().nextInt(10000, 100000);
        String token=jwtService.generateGuestToken(username, guestId);

        return new GuestAuthResponse(token, new UserResponse(guestId, username, "GUEST", null), roomService.getOrCreateDemoRoom());
    }
}
