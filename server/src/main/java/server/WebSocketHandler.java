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

public class WebSocketHandler {

    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final ConnectionManager connectionManager = new ConnectionManager();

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
        UserGameCommand command = gson.fromJson(message, UserGameCommand.class);

        if (command.getCommandType() == UserGameCommand.CommandType.CONNECT) {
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

                connectionManager.add(command.getGameID(), ctx);

                ServerMessage notification = new ServerMessage(
                        ServerMessage.ServerMessageType.NOTIFICATION,
                        "User " + auth.username() + " has joined the game."
                );
                broadcast(command.getGameID(), notification);

                ServerMessage response = new ServerMessage(
                        ServerMessage.ServerMessageType.LOAD_GAME,
                        game.game()
                );
                ctx.send(gson.toJson(response));

            } catch (DataAccessException e) {
                sendError(ctx, "Error: unable to connect to game");
            }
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
        connectionManager.remove(ctx);
    }

    private void broadcast(int gameID, ServerMessage message) {
        String json = gson.toJson(message);

        for (WsContext connection : connectionManager.getConnections(gameID)) {
            connection.send(json);
        }
    }
}