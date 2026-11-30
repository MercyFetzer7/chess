package server;

import io.javalin.websocket.WsContext;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentMap;

public class ConnectionManager {
    private final ConcurrentMap<Integer, Set<WsContext>> connections = new ConcurrentHashMap<>();

    public void add(int gameID, WsContext connection) {
        connections.computeIfAbsent(gameID, id -> ConcurrentHashMap.newKeySet())
                .add(connection);
    }

    public void remove(int gameID, WsContext connection) {
        Set<WsContext> gameConnections = connections.get(gameID);
        if (gameConnections != null) {
            gameConnections.remove(connection);
            if (gameConnections.isEmpty()) {
                connections.remove(gameID, gameConnections);
            }
        }
    }

    public Set<WsContext> getConnections(int gameID) {
        return connections.getOrDefault(gameID, Set.of());
    }

    public void remove(WsContext connection) {
        for (Integer gameID : connections.keySet()) {
            remove(gameID, connection);
        }
    }
}
