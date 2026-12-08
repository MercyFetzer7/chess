package server;

import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsContext;
import model.AuthData;
import model.GameData;
import chess.InvalidMoveException;
import chess.ChessGame;
import chess.ChessPosition;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class WebSocketHandler {

    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final ConnectionManager connectionManager =
            new ConnectionManager();

    private final Map<WsContext, String> connectionUsernames =
            new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    public void onConnect(WsConnectContext ctx) {
        // The client sends CONNECT after establishing the WebSocket.
        ctx.enableAutomaticPings();
    }

    public void onMessage(WsMessageContext ctx) {
        try {
            UserGameCommand command =
                    gson.fromJson(ctx.message(), UserGameCommand.class);

            if (command == null || command.getCommandType() == null) {
                sendError(ctx, "Error: invalid command");
                return;
            }

            switch (command.getCommandType()) {
                case CONNECT -> handleConnect(ctx, command);
                case MAKE_MOVE -> handleMakeMove(ctx, command);
                case RESIGN -> handleResign(ctx, command);
                case LEAVE -> handleLeave(ctx, command);
            }

        } catch (RuntimeException e) {
            sendError(ctx, "Error: unable to process command");
        }
    }

    private void handleConnect(
            WsMessageContext ctx,
            UserGameCommand command
    ) {
        try {
            if (connectionUsernames.containsKey(ctx)) {
                sendError(ctx, "Error: connection already joined a game");
                return;
            }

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

            String color = "an OBSERVER";

            if (username.equals(game.whiteUsername())) {
                color = "WHITE";
            } else if (username.equals(game.blackUsername())) {
                color = "BLACK";
            }

            // Notify existing connections before adding the new connection.
            broadcast(
                    command.getGameID(),
                    new ServerMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            "User " + username
                                    + " has joined the game as " + color + "!"
                    )
            );

            connectionUsernames.put(ctx, username);
            connectionManager.add(command.getGameID(), ctx);

            // Send the current game state to the joining client.
            ctx.send(gson.toJson(
                    new ServerMessage(
                            ServerMessage.ServerMessageType.LOAD_GAME,
                            game.game()
                    )
            ));

            boolean isWhiteTurn =
                    username.equals(game.whiteUsername())
                            && game.game().getTeamTurn()
                            == ChessGame.TeamColor.WHITE;

            boolean isBlackTurn =
                    username.equals(game.blackUsername())
                            && game.game().getTeamTurn()
                            == ChessGame.TeamColor.BLACK;

            if (isWhiteTurn || isBlackTurn) {
                ctx.send(gson.toJson(
                        new ServerMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION,
                                "Game commands: help | move | highlight | redraw | leave | resign"
                        )
                ));
            }

        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to connect to game");
        }
    }

    private boolean isConnectedToGame(
            WsContext ctx,
            int gameID,
            String username
    ) {
        return connectionManager.getConnections(gameID).contains(ctx)
                && username.equals(connectionUsernames.get(ctx));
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

            int gameID = command.getGameID();

            if (!isConnectedToGame(ctx, gameID, auth.username())) {
                sendError(ctx, "Error: not connected to this game");
                return;
            }

            GameData game = gameDAO.getGame(gameID);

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

            boolean isWhite = username.equals(game.whiteUsername());
            boolean isBlack = username.equals(game.blackUsername());

            if (!isWhite && !isBlack) {
                sendError(ctx, "Error: observers cannot make moves");
                return;
            }

            boolean isCorrectPlayer =
                    (turn == ChessGame.TeamColor.WHITE && isWhite)
                            || (turn == ChessGame.TeamColor.BLACK && isBlack);

            if (!isCorrectPlayer) {
                sendError(ctx, "Error: it is not your turn");
                return;
            }

            game.game().makeMove(command.getMove());

            ChessGame.TeamColor nextTurn = game.game().getTeamTurn();

            String nextUsername =
                    nextTurn == ChessGame.TeamColor.WHITE
                            ? game.whiteUsername()
                            : game.blackUsername();

            String gameStatus = null;

            if (game.game().isInCheckmate(nextTurn)) {
                game.game().setGameOver(true);

                String winner = nextTurn == ChessGame.TeamColor.WHITE
                        ? game.blackUsername()
                        : game.whiteUsername();

                gameStatus = nextUsername + " is in checkmate! "
                        + winner + " wins!";

            } else if (game.game().isInStalemate(nextTurn)) {
                game.game().setGameOver(true);
                gameStatus = "Stalemate! Game over.";

            } else if (game.game().isInCheck(nextTurn)) {
                gameStatus = nextUsername + " is in check!";
            }

            gameDAO.updateGame(game);

            // Update the board for every connected client.
            broadcast(
                    gameID,
                    new ServerMessage(
                            ServerMessage.ServerMessageType.LOAD_GAME,
                            game.game()
                    )
            );

            // Notify everyone of the move.
            broadcast(
                    gameID,
                    new ServerMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            "User " + username + " moved from "
                                    + positionToString(
                                    command.getMove().getStartPosition()
                            )
                                    + " to "
                                    + positionToString(
                                    command.getMove().getEndPosition()
                            ) + "."
                    )
            );

            if (gameStatus != null) {
                broadcast(
                        gameID,
                        new ServerMessage(
                                ServerMessage.ServerMessageType.NOTIFICATION,
                                gameStatus
                        )
                );
                return;
            }

            broadcast(
                    gameID,
                    new ServerMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            nextUsername + "'s turn!"
                    )
            );

            // Send the command reminder only to the player whose turn it is.
            ServerMessage commandsNotification = new ServerMessage(
                    ServerMessage.ServerMessageType.NOTIFICATION,
                    "Game commands: help | move | highlight | redraw | leave | resign"
            );

            for (WsContext connection :
                    connectionManager.getConnections(gameID)) {

                if (nextUsername.equals(connectionUsernames.get(connection))) {
                    connection.send(gson.toJson(commandsNotification));
                }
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

            int gameID = command.getGameID();

            if (!isConnectedToGame(ctx, gameID, auth.username())) {
                sendError(ctx, "Error: not connected to this game");
                return;
            }

            GameData game = gameDAO.getGame(gameID);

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
                    username.equals(game.whiteUsername())
                            || username.equals(game.blackUsername());

            if (!isPlayer) {
                sendError(ctx, "Error: observers cannot resign");
                return;
            }

            game.game().setGameOver(true);
            gameDAO.updateGame(game);

            broadcast(
                    gameID,
                    new ServerMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            "User " + username + " has resigned. Game over."
                    )
            );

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

            int gameID = command.getGameID();

            if (!isConnectedToGame(ctx, gameID, auth.username())) {
                sendError(ctx, "Error: not connected to this game");
                return;
            }

            GameData game = gameDAO.getGame(gameID);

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

            // Remove the connection before broadcasting the leave message.
            connectionManager.remove(gameID, ctx);
            connectionUsernames.remove(ctx);

            broadcast(
                    gameID,
                    new ServerMessage(
                            ServerMessage.ServerMessageType.NOTIFICATION,
                            "User " + username + " has left the game."
                    )
            );

        } catch (DataAccessException e) {
            sendError(ctx, "Error: unable to leave game");
        }
    }

    private void sendError(WsContext ctx, String message) {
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

        for (WsContext connection :
                connectionManager.getConnections(gameID)) {
            connection.send(json);
        }
    }

    private String positionToString(ChessPosition position) {
        char column = (char) ('a' + position.getColumn() - 1);
        return column + String.valueOf(position.getRow());
    }
}
