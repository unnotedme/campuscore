package com.campuscore.live;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * LIV-01: one WebSocket per open browser tab. The server pushes small events ("notification", "message")
 * and the page refreshes what it shows; nothing sensitive beyond a title travels over the socket.
 */
@Component
public class LiveHub extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(LiveHub.class);

    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper json;

    public LiveHub(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long user = (Long) session.getAttributes().get(LiveConfig.USER_ATTR);
        sessions.computeIfAbsent(user, k -> ConcurrentHashMap.newKeySet())
                .add(new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long user = (Long) session.getAttributes().get(LiveConfig.USER_ATTR);
        Set<WebSocketSession> set = sessions.get(user);
        if (set != null) set.removeIf(s -> s.getId().equals(session.getId()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Clients only listen; "ping" keeps proxies from closing idle sockets.
    }

    public void send(long userId, Map<String, Object> event) {
        Set<WebSocketSession> set = sessions.get(userId);
        if (set == null || set.isEmpty()) return;
        try {
            TextMessage msg = new TextMessage(json.writeValueAsString(event));
            for (WebSocketSession s : set) {
                try {
                    if (s.isOpen()) s.sendMessage(msg);
                } catch (IOException | IllegalStateException e) {
                    log.debug("Dropping live session {}: {}", s.getId(), e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("Could not serialise live event", e);
        }
    }

    public int connectedUsers() {
        return (int) sessions.values().stream().filter(s -> !s.isEmpty()).count();
    }
}
