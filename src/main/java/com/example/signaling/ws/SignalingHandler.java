package com.example.signaling.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.*;

@Component
public class SignalingHandler extends TextWebSocketHandler {

    private final ObjectMapper mapper = new ObjectMapper();

    // sessionId -> session
    private final Map<String, WebSocketSession> sessions = new HashMap<>();

    // room -> set of sessionIds
    private final Map<String, Set<String>> rooms = new HashMap<>();

    @Override
    public synchronized void afterConnectionEstablished(WebSocketSession session) throws Exception {
        sessions.put(session.getId(), session);

        session.sendMessage(new TextMessage(
                mapper.writeValueAsString(Map.of(
                        "type", "id",
                        "payload", session.getId()
                ))
        ));

        System.out.println("✅ WS connected: " + session.getId());
    }

    @Override
    protected synchronized void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        JsonNode msg = mapper.readTree(message.getPayload());
        String type = msg.get("type").asText();

        if ("join".equals(type)) {
            handleJoin(session, msg);
            return;
        }

        // WebRTC signaling: offer / answer / candidate
        String to = msg.get("to").asText();
        WebSocketSession target = sessions.get(to);

        if (target != null && target.isOpen()) {
            target.sendMessage(new TextMessage(mapper.writeValueAsString(msg)));
        }
    }

    private void handleJoin(WebSocketSession session, JsonNode msg) throws Exception {
        String room = msg.get("room").asText();
        String id = session.getId();

        rooms.putIfAbsent(room, new HashSet<>());
        Set<String> users = rooms.get(room);

        // Send existing users to the new user
        for (String otherId : users) {
            session.sendMessage(new TextMessage(
                    mapper.writeValueAsString(Map.of(
                            "type", "existing-user",
                            "payload", otherId
                    ))
            ));
        }

        // Notify others about the new user
        for (String otherId : users) {
            WebSocketSession other = sessions.get(otherId);
            if (other != null && other.isOpen()) {
                other.sendMessage(new TextMessage(
                        mapper.writeValueAsString(Map.of(
                                "type", "new-user",
                                "payload", id
                        ))
                ));
            }
        }

        users.add(id);
        System.out.println("👤 " + id + " joined room " + room);
    }

    @Override
    public synchronized void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        String id = session.getId();
        sessions.remove(id);

        for (Set<String> users : rooms.values()) {
            users.remove(id);
        }

        // Notify everyone
        for (WebSocketSession s : sessions.values()) {
            if (s.isOpen()) {
                s.sendMessage(new TextMessage(
                        mapper.writeValueAsString(Map.of(
                                "type", "user-left",
                                "payload", id
                        ))
                ));
            }
        }

        System.out.println("❌ WS disconnected: " + id);
    }
}
