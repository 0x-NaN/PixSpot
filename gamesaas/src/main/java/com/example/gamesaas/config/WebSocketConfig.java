package com.example.gamesaas.config;

import com.example.gamesaas.security.StompAuthChannelInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer
{
    private final StompAuthChannelInterceptor stompAuthChannelInterceptor;
    private final AllowedOrigins origins;

    public WebSocketConfig(StompAuthChannelInterceptor stompAuthChannelInterceptor, AllowedOrigins origins)
    {
        this.stompAuthChannelInterceptor=stompAuthChannelInterceptor;
        this.origins=origins;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry)
    {
        // Native WebSocket (no SockJS). The handshake is permitted in SecurityConfig;
        // STOMP CONNECT carries the JWT and is authenticated in the interceptor.
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(origins.values().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry)
    {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration)
    {
        registration.interceptors(stompAuthChannelInterceptor);
    }
}
