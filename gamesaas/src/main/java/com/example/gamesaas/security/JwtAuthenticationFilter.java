package com.example.gamesaas.security;

import com.example.gamesaas.model.User;
import com.example.gamesaas.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter
{
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository)
    {
        this.jwtService=jwtService;
        this.userRepository=userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException
    {
        String authHeader=request.getHeader("Authorization");
        if (authHeader==null || !authHeader.startsWith("Bearer "))
        {
            filterChain.doFilter(request, response);
            return;
        }

        String token=authHeader.substring(7);
        try
        {
            Claims claims=jwtService.extractAllClaims(token);
            String username=claims.getSubject();

            if (username !=null && SecurityContextHolder.getContext().getAuthentication()==null)
            {
                User user;
                if ("GUEST".equals(claims.get("role", String.class)))
                {
                    // Synthetic principal: no Postgres row, negative id avoids collisions (gotcha 1).
                    user=new User();
                    Number guestId=claims.get("guestId", Number.class);
                    user.setId(guestId!=null ? guestId.longValue():0L);
                    user.setUsername(username);
                    user.setPasswordHash("");
                    user.setRole("GUEST");
                }
                else
                {
                    user=userRepository.findByUsername(username).orElse(null);
                }
                if (user !=null)
                {
                    var authorities=List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()));
                    var authToken=new UsernamePasswordAuthenticationToken(user, null, authorities);
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        }
        catch (JwtException | IllegalArgumentException ignored)// multicatch operator here else bitwise OR
        {
            // Invalid or expired token: leave SecurityContext empty so Spring Security rejects protected routes
        }

        filterChain.doFilter(request, response);
    }
}
