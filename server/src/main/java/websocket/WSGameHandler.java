

package websocket;
import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import model.AuthData;
import model.GameData;
import org.eclipse.jetty.websocket.api.Session;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessages;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import java.io.IOException;
import chess.*;
import websocket.commands.MakeMoveCommand;


public class WSGameHandler {


    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final Gson serializer = new Gson();
    private final WSConnections connections = new WSConnections();


    public WSGameHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }


    public void handleMessage(String message, Session session) throws IOException {
        try {
            UserGameCommand command = serializer.fromJson(message, UserGameCommand.class);


            switch (command.getCommandType()) {
                case CONNECT -> connect(command, session);


                case MAKE_MOVE -> {
                    MakeMoveCommand makeMoveCommand = serializer.fromJson(message, MakeMoveCommand.class);
                    makeMove(makeMoveCommand, session);
                }


                case LEAVE -> leave(command, session);


                case RESIGN -> resign(command, session);


                default -> sendError(session, "The command  was not implemented");
            }
        }  catch (Exception exception) {
            sendError(session, "Not able to do command.");
        }
    }


    private void connect(UserGameCommand command, Session  session) throws Exception {


        AuthData authData = authDAO.getAuth(command.getAuthToken());


        if(authData == null) {
            sendError(session, "Invalid auth token.");
            return;
        }


        if(command.getGameID() == null) {
            sendError(session, "Invalid game  ID");
            return;
        }


        GameData game = gameDAO.getGame(command.getGameID());


        if(game == null) {
            sendError(session, "Game doesn't exist");
            return;
        }


        String username = authData.username();
        String playerType;


        if(username.equals(game.whiteUsername())) {
            playerType = "WHITE";
        } else if(username.equals(game.blackUsername())) {
            playerType =  "BLACK";
        } else {
            playerType = "observer";
        }


        connections.addConnection(game.gameID(), username, session);


        LoadGameMessage loadGame = new LoadGameMessage(game.game());


        if(session.isOpen()) {
            session.getRemote().sendString(serializer.toJson(loadGame));
        }


        NotificationMessage notif = new NotificationMessage("Player " + username + " joined the game as " + playerType);


        connections.broadcast(game.gameID(), username, serializer.toJson(notif));
    }


    private void makeMove (MakeMoveCommand command, Session session) throws Exception {
        AuthData authData = authDAO.getAuth(command.getAuthToken());


        if (authData == null) {
            sendError(session, "Invalid auth token");
            return;
        }


        if(command.getGameID() == null) {
            sendError(session, "Invalid game ID");
            return;
        }


        GameData game = gameDAO.getGame(command.getGameID());


        if(game == null) {
            sendError(session, "Game doesn't exist");
            return;
        }


        String username = authData.username();
        ChessGame chessGame = game.game();


        if (chessGame.isGameOver()) {
            sendError(session, "The game is over");
            return;
        }
        ChessGame.TeamColor teamColor;


        if(username.equals(game.whiteUsername())) {
            teamColor = ChessGame.TeamColor.WHITE;
        } else if(username.equals(game.blackUsername())) {
            teamColor =  ChessGame.TeamColor.BLACK;
        } else {
            sendError(session, "As an observer, you can't make a move!");
            return;
        }


        if (chessGame.getTeamTurn() != teamColor) {
            sendError(session, "NOT your turn yet!");
            return;
        }


        ChessMove  move = command.getMove();


        if (move == null) {
            sendError(session, "Invalid move");
            return;
        }


        try {
            chessGame.makeMove(move);
        } catch (InvalidMoveException exc) {
            sendError(session, exc.getMessage());
            return;
        }


        ChessGame.TeamColor  nextPlayerTurn = chessGame.getTeamTurn();


        String gameStatus = null;


        if (chessGame.isInCheckmate(nextPlayerTurn)) {
            chessGame.setGameOver(true);
            gameStatus = nextPlayerTurn + " is in checkmate!" + username + " won the game.";
        } else if (chessGame.isInStalemate(nextPlayerTurn)) {
            chessGame.setGameOver(true);
            gameStatus = "The game ended in a stalemate.";
        } else if (chessGame.isInCheck(nextPlayerTurn)) {
            gameStatus = "Player " + nextPlayerTurn + " is in check.";
        }


        gameDAO.updateGame(game);


        LoadGameMessage loadGameMessage = new LoadGameMessage(chessGame);
        connections.broadcast(game.gameID(), null, serializer.toJson(loadGameMessage));


        NotificationMessage notif = new NotificationMessage(username + " moved from "  + move.getStartPosition() + " to " + move.getEndPosition());


        connections.broadcast(game.gameID(), username, serializer.toJson(notif));


        if (gameStatus != null) {
            NotificationMessage statusNotif = new NotificationMessage(gameStatus);
            connections.broadcast(game.gameID(), null, serializer.toJson(statusNotif));

        }
    }


    private void leave(UserGameCommand command, Session session) throws Exception {
        AuthData authData = authDAO.getAuth(command.getAuthToken());


        if (authData == null) {
            sendError(session, "Invalid auth token");
            return;
        }


        if(command.getGameID() == null) {
            sendError(session, "Invalid game ID");
            return;
        }


        GameData game = gameDAO.getGame(command.getGameID());


        if(game == null) {
            sendError(session, "Game doesn't exist.");
            return;
        }


        String username = authData.username();


        if (username.equals(game.whiteUsername())) {
            gameDAO.updateGame(new GameData(game.gameID(), null, game.blackUsername(), game.gameName(), game.game()));
        }   else if (username.equals(game.blackUsername())) {
            gameDAO.updateGame(new GameData(game.gameID(), game.whiteUsername(), null,
                    game.gameName(), game.game()));
        }


        connections.removeConnection(game.gameID(), username);


        NotificationMessage notif = new NotificationMessage("Player " + username +  " has left the game.");


        connections.broadcast(game.gameID(), username,  serializer.toJson(notif));
    }


    private void resign(UserGameCommand command, Session session) throws Exception {
        AuthData authData = authDAO.getAuth(command.getAuthToken());


        if (authData == null) {
            sendError(session, "Invalid auth token");
            return;
        }


        if(command.getGameID() == null) {
            sendError(session, "Invalid game ID");
            return;
        }


        GameData game = gameDAO.getGame(command.getGameID());


        if(game == null) {
            sendError(session, "Game doesn't exist.");
            return;
        }


        String username = authData.username();


        if (!username.equals(game.whiteUsername()) && !username.equals(game.blackUsername())) {
            sendError(session, "A game observer can't resign");
            return;
        }


        ChessGame chessGame  = game.game();


        if (chessGame.isGameOver()) {
            sendError(session, "The game is over");
            return;
        }


        chessGame.setGameOver(true);
        gameDAO.updateGame(game);


        NotificationMessage notif = new NotificationMessage("Player " + username + " resigned from the game. Game over!");
        connections.broadcast(game.gameID(), null, serializer.toJson(notif));
    }


    private void sendError(Session session, String message) throws IOException {
        ErrorMessages error = new ErrorMessages("Error - " + message);


        if(session.isOpen()) {
            session.getRemote().sendString(serializer.toJson(error));
        }
    }
}

