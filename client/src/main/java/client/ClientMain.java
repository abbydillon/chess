package client;


import model.AuthData;
import model.GameData;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import ui.CreateBoard;
import websocket.ServerMessageObserver;
import websocket.messages.*;
import chess.ChessGame;
import chess.ChessPiece;
import chess.ChessMove;
import chess.ChessPosition;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;


public class ClientMain implements ServerMessageObserver {
    public static void main(String[] args) {
        ClientMain client = new ClientMain(8080);
        client.run();
    }


    private String authToken;
    private List<GameData> games = new ArrayList<>();
    private final CreateBoard board  =  new CreateBoard();


    private volatile ChessGame currentGame;
    private int currentGameID;
    private String playerColor;


    public ClientMain(int port) {
        facade = new ServerFacade(port);
    }


    private enum State {
        SIGNEDOUT,
        SIGNEDIN,
        GAMEPLAY,
        QUIT
    }


    private State state = State.SIGNEDOUT; //  default state
    private final Scanner scanner  = new Scanner(System.in);
    private final ServerFacade facade;


    public void run() {


        System.out.println("Welcome to Chess. Type Help to get started.");
        while (state != State.QUIT) {
            String input = scanner.nextLine();
            if (state == State.SIGNEDOUT) {
                handlePreLogin(input);
            } else if (state == State.SIGNEDIN) { // signed in
                handlePostLogin(input);
            } else {
                handleGameplay(input);
            }
        }
    }


    private void handlePreLogin (String input) {
        if(input.trim().isEmpty()) {
            return;
        }
        String[] loginPieces = input.trim().split("\\s+");
        switch(loginPieces[0].toLowerCase()) {
            case "help" -> printPreLoginHelp();
            case "quit" -> state = State.QUIT;
            case "login"  -> login(loginPieces);
            case "register"  -> register(loginPieces);
            default -> System.out.println("Command not recognized. Try again.");
        }
    }


    private void printPreLoginHelp() {
        System.out.println("register <USERNAME> <PASSWORD> <EMAIL> - to create an account");
        System.out.println("login <USERNAME> <PASSWORD> - to play chess");
        System.out.println("quit - stop playing chess");
        System.out.println("help - with  possible commands");
    }


    private void  login (String[] loginPieces) {
        if(loginPieces.length != 3) {
            System.out.println("Usage: login <USERNAME> <PASSWORD>");
            return;
        }
        try {
            AuthData result = facade.login(loginPieces[1], loginPieces[2]);


            authToken = result.authToken();
            state  = State.SIGNEDIN;
            System.out.println("login worked!");
        } catch (Exception exception) {
            System.out.println("login did not work!");
        }
    }


    private void register (String[] loginPieces) {
        if(loginPieces.length != 4) {
            System.out.println("register <USERNAME> <PASSWORD> <EMAIL> - to create an account");
            return;
        }
        try {
            AuthData result = facade.register(loginPieces[1], loginPieces[2], loginPieces[3]);


            authToken = result.authToken();
            state  = State.SIGNEDIN;
            System.out.println("registration worked! you are now logged in");
        } catch (Exception exception) {
            System.out.println("registration did not work!");
//            System.out.println(exception.getMessage());
        }
    }


    private void handlePostLogin (String input) {
        if(input.trim().isEmpty()) {
            return;
        }
        String[] loginPieces = input.trim().split("\\s+");
        switch(loginPieces[0].toLowerCase()) {
            case "create"  -> createGame(loginPieces);
            case "list"  -> listGames();
            case "join"  -> joinGame(loginPieces);
            case "observe"  -> observeGame(loginPieces);
            case "logout"  -> logout();
            case "quit" -> state = State.QUIT;
            case "help" -> printPostLoginHelp();
            default -> System.out.println("Command not recognized. Try again.");
        }
    }


    private void printPostLoginHelp() {
        System.out.println("create <NAME> - a game");
        System.out.println("list - games");
        System.out.println("join <ID> [WHITE | BLACK] - a game");
        System.out.println("observe <ID> - a game");
        System.out.println("logout - when you are done");
        System.out.println("quit - stop playing chess");
        System.out.println("help - with possible commands");
    }


    private void handleGameplay(String input)  {
        if(input.trim().isEmpty()) {
            return;
        }


        String[] pieces = input.trim().split("\\s+");


        switch (pieces[0].toLowerCase())  {
            case "help" -> printGameplayHelp();
            case "redraw" -> redrawBoard();
            case "move" -> makeMove(pieces);
            case "leave" -> leaveGame();
            case "resign" -> resignGame();
            case "highlight" -> highlightMoves(pieces);
            default -> System.out.println("Try another input command.");
        }
    }


    private void printGameplayHelp() {
        System.out.println("help - display possible  actions");
        System.out.println("redraw - redraw the chess board");
        System.out.println("leave - removes a user");
        System.out.println("move <START> <END> -make a move");
        System.out.println("resign - resign from the game");
        System.out.println("highlight <POSITION> - highlight legal moves");
    }


    private ChessPosition changePosition (String position) {
        position = position.toLowerCase();


        if(!position.matches("[a-h][1-8]")) {
            throw new IllegalArgumentException("Not a valid chess position");
        }


        int col = position.charAt(0) - 'a' + 1;
        int row = position.charAt(1) - '0';


        return new ChessPosition(row, col);
    }


    private void makeMove(String[] pieces) {
        if(pieces.length != 3) {
            System.out.println("Usage: move <START> <END>");
            return;
        }


        if (currentGame == null) {
            System.out.println("There is no current game to move pieces for");
            return;
        }


        if ("OBSERVER".equals(playerColor)) {
            System.out.println("Game observers can't make moves");
            return;
        }


        try {
            ChessPosition start = changePosition(pieces[1]);
            ChessPosition end = changePosition(pieces[2]);


            ChessPiece.PieceType promotion = getPromotion(start, end);


            ChessMove move = new ChessMove(start, end, promotion);
            facade.makeMove(authToken, currentGameID, move);
        } catch (IllegalArgumentException exc) {
            System.out.println(exc.getMessage());
        } catch (Exception exception) {
            System.out.println("Not able to make the move");
        }
    }


    private ChessPiece.PieceType getPromotion(ChessPosition start, ChessPosition end) {
        ChessPiece piece = currentGame.getBoard().getPiece(start);


        if (piece != null && piece.getPieceType() == ChessPiece.PieceType.PAWN
                && ((piece.getTeamColor() == ChessGame.TeamColor.WHITE && end.getRow() == 8)
                || (piece.getTeamColor() == ChessGame.TeamColor.BLACK && end.getRow() == 1))) {
            System.out.println("Choose piece: QUEEN, ROOK, BISHOP, or KNIGHT ");
            String pieceChoice  =  scanner.nextLine().trim().toUpperCase();




            return switch (pieceChoice) {
                case "QUEEN", "ROOK", "BISHOP", "KNIGHT" -> ChessPiece.PieceType.valueOf(pieceChoice);
                default -> throw new IllegalArgumentException("Invalid piece choice");
            };
        }


        return null;
    }


    private void leaveGame() {
        try {
            facade.leaveGame(authToken, currentGameID);


            currentGameID = 0;
            currentGame = null;
            playerColor = null;
            state = State.SIGNEDIN;


            System.out.println("You have left the game");
        } catch (Exception exc) {
            System.out.println("Not able to leave the game");
        }
    }


    private void resignGame() {
        if ("OBSERVER".equals(playerColor)) {
            System.out.println("Game observers can't resign from the game");
            return;
        }


        System.out.println("Confirm you want tto resign: 'yes' or 'no'");


        if(!scanner.nextLine().trim().equalsIgnoreCase("yes")) {
            System.out.println("Resign attempt cancelled");
            return;
        }


        try {
            facade.resignGame(authToken, currentGameID);
        }  catch (Exception exc) {
            System.out.println("Not able to resign");
        }


    }


    private void highlightMoves(String[] pieces) {


        if (pieces.length != 2) {
            System.out.println("Usage: highlight <POSITION>");
            return;
        }


        if (currentGame == null) {
            System.out.println("no current game to highlight");
            return;
        }


        try {
            ChessPosition start = changePosition(pieces[1]);
            Collection<ChessMove> moves = currentGame.validMoves(start);


            if (moves == null) {
                System.out.println("There isn’t a piece at that spot.");
                return;
            }


            Set<ChessPosition> moveOptions = new HashSet<>();


            for (ChessMove move : moves) {
                moveOptions.add(move.getEndPosition());
            }


            if("BLACK".equals(playerColor)) {
                board.drawBlackBoard(currentGame.getBoard(), start, moveOptions);
            } else {
                board.drawWhiteBoard(currentGame.getBoard(), start, moveOptions);
            }


        } catch (IllegalArgumentException exc) {
            System.out.println(exc.getMessage());
        }


    }


    private void createGame (String[] loginPieces) {
        if(loginPieces.length != 2) {
            System.out.println("Usage: create <NAME>");
            return;
        }
        try {
            facade.createGame(authToken, loginPieces[1]);
            System.out.println("game created!");
        } catch (Exception exception) {
            System.out.println("game was not created!");
        }
    }


    private void  listGames () {
        try {
            var result = facade.listGames(authToken);
            games = new ArrayList<>(result.games());


            if(games.isEmpty()) {
                System.out.println("There are no games");
                return;
            }
            for (int i = 0; i < games.size(); i++) {
                GameData game = games.get(i);
                System.out.println((i+1) + " "  + game.gameName() + " White: " +
                        game.whiteUsername() + " Black: " + game.blackUsername());
            }
        } catch (Exception exception) {
            System.out.println("Not able to list games");
        }
    }


    private void joinGame(String[] loginPieces) {
        if(loginPieces.length != 3) {
            System.out.println("Usage: join <ID> <WHITE | BLACK>");
            return;
        }
        try {
            int gameNumber = Integer.parseInt(loginPieces[1]);


            if  (gameNumber <  1 ||  gameNumber > games.size()) {
                System.out.println("Not a valid game number");
                return;
            }


            String color = loginPieces[2].toUpperCase();
            if(!color.equals("WHITE") && !color.equals("BLACK")) {
                System.out.println("Color has to be WHITE or BLACK");
                return;
            }


            GameData game = games.get(gameNumber - 1);
            facade.joinGame(authToken, color, game.gameID());

            currentGameID = game.gameID();
            playerColor  = color;
            currentGame = null;

            facade.connectToGame(authToken, currentGameID, this);
            state = State.GAMEPLAY;


            System.out.println("Successfully joined the game!");
        } catch (NumberFormatException exception) {
            System.out.println("The input for the game number must be a number");
        } catch (Exception exception) {
            System.out.println("Unable to join the game!");
        }
    }

    private void observeGame(String[] loginPieces) {
        if(loginPieces.length != 2) {
            System.out.println("Usage: observe <ID>");
            return;
        }
        try {
            int gameNumber = Integer.parseInt(loginPieces[1]);

            if  (gameNumber <  1 ||  gameNumber > games.size()) {
                System.out.println("Not a valid game number");
                return;
            }

            GameData game = games.get(gameNumber - 1);
            currentGameID = game.gameID();
            playerColor = "OBSERVER";
            currentGame = null;
            facade.connectToGame(authToken, currentGameID, this);
            state = State.GAMEPLAY;

            System.out.println("Observing Game: "  + game.gameName());
        }  catch (NumberFormatException exception) {
            System.out.println("The input for the game number must be a number");
        } catch (Exception exception) {
            System.out.println("Unable to observe the game!");
        }
    }


    private void logout() {
        try {
            facade.logoutRequest(authToken);
            authToken = null;
            games.clear();
            state  = State.SIGNEDOUT;
            System.out.println("logout worked!");
        } catch (Exception exception) {
            System.out.println("logout did not work!");
        }
    }

    @Override
    public void notify(ServerMessage message) {
        switch (message.getServerMessageType())  {
            case LOAD_GAME -> {
                LoadGameMessage loadGame = (LoadGameMessage) message;
                currentGame = loadGame.getGame();
                redrawBoard();
            }

            case ERROR -> {
                ErrorMessages error = (ErrorMessages) message;
                System.out.println(error.getErrorMessage());
            }

            case NOTIFICATION -> {
                NotificationMessage notif = (NotificationMessage) message;
                System.out.println(notif.getNotificationMessage());
            }
        }
    }

    private void redrawBoard() {
        if (currentGame == null) {
            System.out.println("No current game");
            return;
        }

        if("BLACK".equals(playerColor)) {
            board.drawBlackBoard(currentGame.getBoard());
        }  else {
            board.drawWhiteBoard(currentGame.getBoard());
        }
    }

}
