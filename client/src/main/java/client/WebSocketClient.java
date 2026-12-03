package client;

import com.google.gson.Gson;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import chess.ChessMove;
import chess.ChessGame;
import chess.ChessGame.TeamColor;


public class WebSocketClient {

    private final Gson gson = new Gson();
    private final String authToken;
    private final int gameID;
    private WebSocket webSocket;
    private final boolean whitePerspective;
    private volatile ChessGame latestGame;

    public WebSocketClient(String authToken, int gameID, boolean whitePerspective) {
        this.authToken = authToken;
        this.gameID = gameID;
        this.whitePerspective = whitePerspective;
    }

    public CompletableFuture<WebSocket> connect() {
        URI uri = URI.create("ws://localhost:8080/ws");

        return HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(uri, new Listener())
                .thenApply(socket -> {
                    webSocket = socket;

                    UserGameCommand command = new UserGameCommand(
                            UserGameCommand.CommandType.CONNECT,
                            authToken,
                            gameID
                    );

                    sendCommand(command);
                    return socket;
                });
    }

    public void leave() {
        UserGameCommand command = new UserGameCommand(
                UserGameCommand.CommandType.LEAVE,
                authToken,
                gameID
        );

        sendCommand(command);
    }

    private void sendCommand(UserGameCommand command) {
        if (webSocket == null) {
            System.out.println("WebSocket is not connected.");
            return;
        }

        webSocket.sendText(gson.toJson(command), true);
    }

    private class Listener implements WebSocket.Listener {
        private final StringBuilder messageBuilder = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            System.out.println("WebSocket connected.");
            WebSocket.Listener.super.onOpen(webSocket);
        }

        @Override
        public CompletableFuture<?> onText(
                WebSocket webSocket,
                CharSequence data,
                boolean last
        ) {
            messageBuilder.append(data);

            if (last) {
                ServerMessage message =
                        gson.fromJson(messageBuilder.toString(), ServerMessage.class);

                messageBuilder.setLength(0);

                switch (message.getServerMessageType()) {
                    case LOAD_GAME -> {
                        latestGame = message.getGame();
                        ClientMain.printBoard(latestGame, whitePerspective);
                    }
                    case NOTIFICATION ->
                            System.out.println(message.getMessage());
                    case ERROR ->
                            System.out.println("WebSocket error: " + message.getErrorMessage());
                }
            }

            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            System.out.println("WebSocket error: " + error.getMessage());
        }
    }
    public void makeMove(ChessMove move) {
        UserGameCommand command = new UserGameCommand(
                UserGameCommand.CommandType.MAKE_MOVE,
                authToken,
                gameID,
                move
        );
        sendCommand(command);
    }
    public void resign() {
        UserGameCommand command = new UserGameCommand(
                UserGameCommand.CommandType.RESIGN,
                authToken,
                gameID
        );
        sendCommand(command);
    }
    public boolean isMyTurn() {
        if (latestGame == null) {
            return false;
        }

        TeamColor myColor = whitePerspective ? TeamColor.WHITE : TeamColor.BLACK;
        return latestGame.getTeamTurn() == myColor;
    }

    public void redraw() {
        if (latestGame == null) {
            System.out.println("Game state is not available yet.");
            return;
        }

        ClientMain.printBoard(latestGame, whitePerspective);
    }

    public ChessGame getLatestGame() {
        return latestGame;
    }
}