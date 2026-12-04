package websocket;

import com.google.gson.Gson;
import jakarta.websocket.*;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessages;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.net.URI;

public class WebsocketCommunicator extends Endpoint {

    private Session session;
    private final Gson serializer = new Gson();
    private final ServerMessageObserver observer;

    public WebsocketCommunicator(int port, ServerMessageObserver observer) throws Exception {
        this.observer  = observer;

        URI uri = URI.create("ws://localhost:" +  port + "/ws");

        WebSocketContainer container = ContainerProvider.getWebSocketContainer();

        session = container.connectToServer(this, uri);
    }

    public void onOpen(Session session, EndpointConfig config) {
        this.session = session;
        session.addMessageHandler(String.class, this::onMessage);
    }

    private void onMessage(String message) {
        try {
            ServerMessage serverMessage =  serializer.fromJson(message, ServerMessage.class);

            switch (serverMessage.getServerMessageType()) {
                case LOAD_GAME -> observer.notify(serializer.fromJson(message, LoadGameMessage.class));
                case ERROR -> observer.notify(serializer.fromJson(message, ErrorMessages.class));
                case NOTIFICATION -> observer.notify(serializer.fromJson(message, NotificationMessage.class));
            }
        } catch (Throwable throwable) {
            throwable.printStackTrace();
        }
    }

    public void send(UserGameCommand command) throws IOException {
        if (session == null || !session.isOpen()) {
            throw new IOException("Websocket not connected.");
        }

        session.getBasicRemote().sendText(serializer.toJson(command));
    }

    public void close() throws IOException {
        if(session != null &&  session.isOpen()) {
            session.close();
        }
    }
}
