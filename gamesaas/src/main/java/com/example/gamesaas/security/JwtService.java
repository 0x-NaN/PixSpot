package com.example.gamesaas.security;

import com.example.gamesaas.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;

@Service
public class JwtService
{
    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtService(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.expiration-ms}") long expirationMs, Environment env)
    {
        if (secret.isBlank() && !env.matchesProfiles("prod"))
        {
            this.secretKey=Jwts.SIG.HS256.key().build();
        }
        else
        {
            byte[] key;
            try { key=Decoders.BASE64.decode(secret); }
            catch (RuntimeException e) { throw new IllegalArgumentException("APP_JWT_SECRET must be valid Base64"); }
            if (key.length<32 || (env.matchesProfiles("prod") && new String(key, java.nio.charset.StandardCharsets.UTF_8).startsWith("my-super-secret-gamesaas")))
            {
                throw new IllegalArgumentException("APP_JWT_SECRET must be a fresh Base64-encoded key of at least 32 bytes");
            }
            this.secretKey=Keys.hmacShaKeyFor(key);
        }
        this.expirationMs = expirationMs;
    }

    public String generateToken(User user)
    {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(secretKey)
                .compact();
    }

    public String generateGuestToken(String username, long guestId)
    {
        long now=System.currentTimeMillis();
        long guestExpirationMs=30L*60*1000;
        return Jwts.builder()
                .subject(username)
                .claim("role", "GUEST")
                .claim("guestId", guestId)
                .issuedAt(new Date(now))
                .expiration(new Date(now+guestExpirationMs))
                .signWith(secretKey)
                .compact();
    }

    public Claims extractAllClaims(String token)
    {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
// you can kinda feel the flow of the code here....
// people really used to write this from scratch....
