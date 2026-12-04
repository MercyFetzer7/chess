package server;

import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import dataaccess.DataAccessException;
import model.AuthData;
import model.GameData;
import websocket.messages.ServerMessage;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsContext;
import chess.InvalidMoveException;
import chess.ChessGame;
import chess.ChessPosition;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class WebSocketHandler {

    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final ConnectionManager connectionManager = new ConnectionManager();
    private final Map<WsContext, String> connectionUsernames = new ConcurrentHashMap<>();

    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    private final Gson gson = new Gson();

    public void onConnect(WsConnectContext ctx) {
        // Connection handling
    }

    public void onMessage(WsMessageContext ctx) {
        String message = ctx.message();
        UserGameCommand command =
                gson.fromJson(message, UserGameCommand.class);

        switch (command.getCommandType()) {
            case CONNECT -> handleConnect(ctx, command);
            case MAKE_MOVE -> handleMakeMove(ctx, command);
            case RESIGN -> handleResign(ctx, command);
            case LEAVE -> handleLeave(ctx, command);
        }
    }

    private void handleConnect(
            WsMessageContext ctx,
            UserGameCommand command
    ) {
        try {
            AuthData auth = authDAO.getAuth(command.getAuthToken());

            if (auth == null) {
                sendError(ctx, "Error: invalid authentication token");
                return;
            }

            GameData game = gameDAO.getGame(command.getGameID());

            if (game == null) {
                sendError(ctx, "Error: game not found");
                return;
            }

            connectionUsernames.put(ctx, auth.username());

            String color = "an OBSERVER";

            if (auth.username().equals(game.whiteUsername())) {
                color = "WHITE";
            } else if (auth.username().equals(game.blackUsername())) {
                color = "BLACK";
            }

            ServerMessage notification = new ServerMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    "User " + auth.username() + " has joined the game as " + color + "!"
            );

            broadcast(command.getGameID(), notification);

            connectionManager.add(command.getGameID(), ctx);

            ServerMessage response = new ServerMessage(
                    ServerMessage.ServerMessageType.LOAD_GAME,
                    game.game()
            );

            ctx.send(gson.toJson(response));

            boolean isWhiteTurn = auth.username().equals(game.whiteUsername())
                    && game.game().getTeamTurn() == ChessGame.TeamColor.WHITE;

            boolean isBlackTurn = auth.username().equals(game.blackUsername())
                    && game.game().getTeamTurn() == ChessGame.TeamColor.BLACK;

            if (isWhiteTurn || isBlackTurn) {
                ServerMessage commands = new ServerMessage(
                        ServerMessage.ServerMessageType.NOTIFICATION,
                        "Game commands: help | move | highlight | redraw | leave | resign"
                );

                ctx.send(gson.toJson(commands));
            }

        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to connect to game");
        }
    }

    private void handleMakeMove(
            WsMessageContext ctx,
            UserGameCommand command
    ) {
        try {
            AuthData auth = authDAO.getAuth(command.getAuthToken());
            if (auth == null) {
                sendError(ctx, "Error: invalid authentication token");
                return;
            }

            GameData game = gameDAO.getGame(command.getGameID());
            if (game == null) {
                sendError(ctx, "Error: game not found");
                return;
            }

            if (game.game().isGameOver()) {
                sendError(ctx, "Error: game is already over");
                return;
            }

            if (command.getMove() == null) {
                sendError(ctx, "Error: missing move");
                return;
            }

            String username = auth.username();
            ChessGame.TeamColor turn = game.game().getTeamTurn();

            boolean isPlayer =
                    username.equals(game.whiteUsername()) ||
                            username.equals(game.blackUsername());

            boolean isCorrectPlayer =
                    (turn == ChessGame.TeamColor.WHITE &&
                            username.equals(game.whiteUsername())) ||
                            (turn == ChessGame.TeamColor.BLACK &&
                                    username.equals(game.blackUsername()));

            if (!isPlayer || !isCorrectPlayer) {
                sendError(ctx, "Error: you are not allowed to make this move");
                return;
            }

            game.game().makeMove(command.getMove());

            ChessGame.TeamColor nextTurn = game.game().getTeamTurn();
            String gameStatus = null;

            if (game.game().isInCheckmate(nextTurn)) {
                game.game().setGameOver(true);
                gameStatus = "Checkmate! Game over.";
            } else if (game.game().isInStalemate(nextTurn)) {
                game.game().setGameOver(true);
                gameStatus = "Stalemate! Game over.";
            } else if (game.game().isInCheck(nextTurn)) {
                gameStatus = "Check!";
            }

            gameDAO.updateGame(game);

            ServerMessage response = new ServerMessage(
                    ServerMessage.ServerMessageType.LOAD_GAME,
                    game.game()
            );
            broadcast(command.getGameID(), response);

            ServerMessage notification = new ServerMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    "User " + username + " moved from "
                            + positionToString(command.getMove().getStartPosition())
                            + " to "
                            + positionToString(command.getMove().getEndPosition()) + "."
            );

            broadcast(command.getGameID(), notification);

            if (gameStatus == null) {
                String nextPlayer = nextTurn == ChessGame.TeamColor.WHITE
                        ? "White"
                        : "Black";

                String turnMessage = nextPlayer + "'s turn!";

                String nextUsername = nextTurn == ChessGame.TeamColor.WHITE
                        ? game.whiteUsername()
                        : game.blackUsername();

                ServerMessage turnNotification = new ServerMessage(
                        ServerMessage.ServerMessageType.NOTIFICATION,
                        turnMessage
                );

                ServerMessage commandsNotification = new ServerMessage(
                        ServerMessage.ServerMessageType.NOTIFICATION,
                        "Game commands: help | move | highlight | redraw | leave | resign"
                );

                for (WsContext connection : connectionManager.getConnections(command.getGameID())) {
                    connection.send(gson.toJson(turnNotification));

                    if (nextUsername.equals(connectionUsernames.get(connection))) {
                        connection.send(gson.toJson(commandsNotification));
                    }
                }
            }

            if (gameStatus != null) {
                ServerMessage statusNotification = new ServerMessage(
                        ServerMessage.ServerMessageType.NOTIFICATION,
                        gameStatus
                );

                broadcast(command.getGameID(), statusNotification);
            }

        } catch (InvalidMoveException e) {
            sendError(ctx, "Error: invalid move");
        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to make move");
        }
    }

    private void handleResign(
            WsMessageContext ctx,
            UserGameCommand command
    ) {
        try {
            AuthData auth = authDAO.getAuth(command.getAuthToken());

            if (auth == null) {
                sendError(ctx, "Error: invalid authentication token");
                return;
            }

            GameData game = gameDAO.getGame(command.getGameID());

            if (game == null) {
                sendError(ctx, "Error: game not found");
                return;
            }

            if (game.game().isGameOver()) {
                sendError(ctx, "Error: game is already over");
                return;
            }

            String username = auth.username();

            boolean isPlayer =
                    username.equals(game.whiteUsername()) ||
                            username.equals(game.blackUsername());

            if (!isPlayer) {
                sendError(ctx, "Error: observers cannot resign");
                return;
            }

            game.game().setGameOver(true);
            gameDAO.updateGame(game);

            ServerMessage notification = new ServerMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    "User " + username + " has resigned. Game over."
            );

            broadcast(command.getGameID(), notification);

        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to resign");
        }
    }

    private void handleLeave(
            WsMessageContext ctx,
            UserGameCommand command
    ) {
        try {
            AuthData auth = authDAO.getAuth(command.getAuthToken());

            if (auth == null) {
                sendError(ctx, "Error: invalid authentication token");
                return;
            }

            GameData game = gameDAO.getGame(command.getGameID());

            if (game == null) {
                sendError(ctx, "Error: game not found");
                return;
            }

            String username = auth.username();

            boolean isWhite = username.equals(game.whiteUsername());
            boolean isBlack = username.equals(game.blackUsername());

            if (isWhite || isBlack) {
                GameData updatedGame = new GameData(
                        game.gameID(),
                        isWhite ? null : game.whiteUsername(),
                        isBlack ? null : game.blackUsername(),
                        game.gameName(),
                        game.game()
                );

                gameDAO.updateGame(updatedGame);
            }

            connectionManager.remove(command.getGameID(), ctx);
            connectionUsernames.remove(ctx, auth.username());


            ServerMessage notification = new ServerMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    "User " + username + " has left the game."
            );

            broadcast(command.getGameID(), notification);

        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to leave game");
        }
    }

    private void sendError(WsMessageContext ctx, String message) {
        ServerMessage response = new ServerMessage(
                ServerMessage.ServerMessageType.ERROR,
                message,
                true
        );
        ctx.send(gson.toJson(response));
    }

    public void onClose(WsCloseContext ctx) {
        connectionUsernames.remove(ctx);
        connectionManager.remove(ctx);
    }
    private void broadcast(int gameID, ServerMessage message) {
        String json = gson.toJson(message);

        for (WsContext connection : connectionManager.getConnections(gameID)) {
            connection.send(json);
        }
    }
    private String positionToString(ChessPosition position) {
        char column = (char) ('a' + position.getColumn() - 1);
        return column + String.valueOf(position.getRow());
    }

    private void broadcastExcept(
            int gameID,
            ServerMessage message,
            WsContext excludedConnection
    ) {
        String json = gson.toJson(message);

        for (WsContext connection : connectionManager.getConnections(gameID)) {
            if (!connection.equals(excludedConnection)) {
                connection.send(json);
            }
        }
    }
}