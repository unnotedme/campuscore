package com.campuscore.live;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

/** LIV-02: the socket at /ws authenticates with the same JWT, passed as ?token= (browsers cannot set headers). */
@Configuration
@EnableWebSocket
public class LiveConfig implements WebSocketConfigurer {
    static final String USER_ATTR = "campuscore.userId";

    private final LiveHub hub;
    private final JwtDecoder jwtDecoder;
    private final List<String> origins;

    public LiveConfig(LiveHub hub, JwtDecoder jwtDecoder, @Value("${campuscore.cors.allowed-origins}") List<String> origins) {
        this.hub = hub;
        this.jwtDecoder = jwtDecoder;
        this.origins = origins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(hub, "/ws").addInterceptors(new HandshakeInterceptor() {
            @Override
            public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                           Map<String, Object> attributes) {
                if (!(request instanceof ServletServerHttpRequest servlet)) return false;
                String token = servlet.getServletRequest().getParameter("token");
                if (token == null) return false;
                try {
                    attributes.put(USER_ATTR, Long.valueOf(jwtDecoder.decode(token).getSubject()));
                    return true;
                } catch (JwtException | NumberFormatException e) {
                    return false;
                }
            }

            @Override
            public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception e) {}
        }).setAllowedOrigins(origins.toArray(String[]::new));
    }
}
