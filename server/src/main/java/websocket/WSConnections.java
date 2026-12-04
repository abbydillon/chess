package websocket;
import org.eclipse.jetty.websocket.api.Session;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class WSConnections {
    private final Map<Integer, Map<String, Session>> connections = new ConcurrentHashMap<>();

    public void addConnection(int gameID, String username, Session session) {
        connections.computeIfAbsent(gameID, id -> new ConcurrentHashMap<>()).put(username, session);
    }

    public void removeConnection(int gameID, String username) {
        var gameConnections = connections.get(gameID);

        if (gameConnections != null) {
            gameConnections.remove(username);
        }
    }

    public void broadcast(int gameID, String userToSkip, String message) throws IOException {
        var gameConnections = connections.get(gameID);

        if (gameConnections == null) {
            return;
        }

        for (var entry : gameConnections.entrySet()) {
            String username = entry.getKey();
            Session session = entry.getValue();

            if (!username.equals(userToSkip) && session.isOpen()) {
                session.getRemote().sendString(message);
            }
        }
    }
}
