package server;

import dataaccess.*;
import io.javalin.*;
import service.*;
import com.google.gson.Gson;
import service.exception.AlreadyTakenException;
import service.exception.BadRequestException;
import service.exception.ColorTakenException;
import service.exception.IncorrectCredentialsException;
import dataaccess.sql.SqlGameDAO;
import dataaccess.sql.SqlAuthDAO;
import dataaccess.sql.SqlUserDAO;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessages;

public class Server {

    private final Javalin javalin;

    public Server() {
        javalin = Javalin.create(config -> config.staticFiles.add("web"));

        try {
            DatabaseManager.createTables();
        } catch (DataAccessException exception) {
            throw new RuntimeException("Failed to initialize database", exception);
        }

        SqlUserDAO userDAO = new SqlUserDAO();
        SqlAuthDAO authDAO = new SqlAuthDAO();
        SqlGameDAO gameDAO = new SqlGameDAO();

        Clear clearing = new Clear(userDAO, authDAO, gameDAO);
        UserService userService = new UserService(userDAO, authDAO);
        GameService gameService = new GameService(authDAO, gameDAO);

        Gson serializer = new Gson();

        registerClearEndpoint(clearing);
        registerUserEndpoints(userService, serializer);
        registerGameEndpoints(gameService, serializer);
        registerWebsocketEndpoint(serializer);
    }

    private void registerClearEndpoint(Clear clearing) {

        javalin.delete("/db", ctx -> {
            try {
                clearing.clear();
                ctx.status(200);
                ctx.result("{}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });
    }

    private void registerUserEndpoints(UserService userService, Gson serializer) {
        javalin.post("/user", ctx -> {
            try {
                RegisterRequest registerRequest = serializer.fromJson(ctx.body(), RegisterRequest.class);
                RegisterResult registerResult = userService.register(registerRequest);

                ctx.status(200);
                ctx.result(serializer.toJson(registerResult));
            } catch (BadRequestException exception) {
                ctx.status(400);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (AlreadyTakenException exception) {
                ctx.status(403);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });

        javalin.post("/session", ctx -> {
            try {
                LoginRequest loginRequest = serializer.fromJson(ctx.body(), LoginRequest.class);
                LoginResult loginResult = userService.login(loginRequest);

                ctx.status(200);
                ctx.result(serializer.toJson(loginResult));
            } catch (BadRequestException exception) {
                ctx.status(400);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (IncorrectCredentialsException exception) {
                ctx.status(401);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });

        javalin.delete("/session", ctx -> {
            try {
                String authToken = ctx.header("authorization");
                LogoutRequest logoutRequest = new LogoutRequest(authToken);
                userService.logout(logoutRequest);

                ctx.status(200);
                ctx.result("{}");
            } catch (IncorrectCredentialsException exception) {
                ctx.status(401);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });
    }
    private void registerGameEndpoints (GameService gameService, Gson serializer) {
        javalin.post("/game", ctx -> {
            try{
                String authToken = ctx.header("authorization");

                CreateGameRequest createGameRequest = serializer.fromJson(ctx.body(), CreateGameRequest.class);
                CreateGameResult createGameResult = gameService.createGame(authToken, createGameRequest);

                ctx.status(200);
                ctx.result(serializer.toJson(createGameResult));
            } catch (BadRequestException exception) {
                ctx.status(400);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (IncorrectCredentialsException exception) {
                ctx.status(401);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });


        javalin.put("/game", ctx -> {
            try{
                String authToken = ctx.header("authorization");

                JoinGameRequest joinGameRequest = serializer.fromJson(ctx.body(), JoinGameRequest.class);

                gameService.joinGame(authToken, joinGameRequest);

                ctx.status(200);
                ctx.result("{}");
            } catch (BadRequestException exception) {
                ctx.status(400);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (IncorrectCredentialsException exception) {
                ctx.status(401);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (ColorTakenException exception) {
                ctx.status(403);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });


        javalin.get("/game", ctx -> {
            try{
                String authToken = ctx.header("authorization");

                ListGameResult listGameResult = gameService.listGames(authToken);

                ctx.status(200);
                ctx.result(serializer.toJson(listGameResult));
            } catch (IncorrectCredentialsException exception) {
                ctx.status(401);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            } catch (DataAccessException exception) {
                ctx.status(500);
                ctx.result("{\"message\":\"Error: " + exception.getMessage() + "\"}");
            }
        });
    }

    private void registerWebsocketEndpoint(Gson serializer) {
        javalin.ws("/ws", ws -> {ws.onConnect(ctx -> System.out.println("Websocket is connected."));
        ws.onMessage(ctx -> {

            try {
                UserGameCommand command = serializer.fromJson(ctx.message(), UserGameCommand.class);
                System.out.println(command.getCommandType());

            } catch (Exception e) {
                ErrorMessages error = new ErrorMessages("Error ->  incorrect command.");
                ctx.send(serializer.toJson(error));
            }
        });

        ws.onClose(ctx -> {System.out.println("Websocket  disconnected.");
        });
        });
    }

    public int run(int desiredPort) {
        javalin.start(desiredPort);
        return javalin.port();
    }

    public void stop() {
        javalin.stop();
    }
}
