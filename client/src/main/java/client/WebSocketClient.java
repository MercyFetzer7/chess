package client;

import com.google.gson.Gson;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import chess.ChessMove;
import chess.ChessGame;
import chess.ChessGame.TeamColor;

public class WebSocketClient {

    private final Gson gson = new Gson();

    private final String authToken;
    private final int gameID;
    private final boolean whitePerspective;

    private WebSocket webSocket;
    private volatile ChessGame latestGame;

    private final CompletableFuture<ChessGame> initialGame =
            new CompletableFuture<>();

    public WebSocketClient(
            String authToken,
            int gameID,
            boolean whitePerspective
    ) {
        this.authToken = authToken;
        this.gameID = gameID;
        this.whitePerspective = whitePerspective;
    }

    public CompletableFuture<WebSocket> connect() {
        URI uri = URI.create("ws://localhost:8080/ws");

        return HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(uri, new Listener())
                .thenCompose(socket -> {
                    webSocket = socket;

                    UserGameCommand command = new UserGameCommand(
                            UserGameCommand.CommandType.CONNECT,
                            authToken,
                            gameID
                    );

                    return socket.sendText(gson.toJson(command), true)
                            .thenApply(result -> socket);
                });
    }

    public CompletableFuture<ChessGame> getInitialGame() {
        return initialGame;
    }

    public ChessGame getLatestGame() {
        return latestGame;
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

    public void leave() {
        UserGameCommand command = new UserGameCommand(
                UserGameCommand.CommandType.LEAVE,
                authToken,
                gameID
        );

        sendCommand(command);
    }

    public boolean isMyTurn() {
        if (latestGame == null) {
            return false;
        }

        TeamColor myColor = whitePerspective
                ? TeamColor.WHITE
                : TeamColor.BLACK;

        return latestGame.getTeamTurn() == myColor;
    }

    public void redraw() {
        if (latestGame == null) {
            System.out.println("Game state is not available yet.");
            return;
        }

        ClientMain.printBoard(latestGame, whitePerspective);
    }

    private void sendCommand(UserGameCommand command) {
        if (webSocket == null) {
            System.out.println("WebSocket is not connected.");
            return;
        }

        webSocket.sendText(gson.toJson(command), true)
                .exceptionally(error -> {
                    System.out.println(
                            "Unable to send command: " + error.getMessage()
                    );
                    return null;
                });
    }

    private class Listener implements WebSocket.Listener {

        private final StringBuilder messageBuilder = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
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
                String json = messageBuilder.toString();
                messageBuilder.setLength(0);

                try {
                    ServerMessage message =
                            gson.fromJson(json, ServerMessage.class);

                    if (message == null
                            || message.getServerMessageType() == null) {
                        System.out.println("Received invalid server message.");
                    } else {
                        handleServerMessage(message);
                    }

                } catch (RuntimeException e) {
                    System.out.println(
                            "Unable to read server message: " + e.getMessage()
                    );
                }
            }

            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        private void handleServerMessage(ServerMessage message) {
            switch (message.getServerMessageType()) {
                case LOAD_GAME -> {
                    latestGame = message.getGame();

                    if (latestGame != null) {
                        initialGame.complete(latestGame);

                        ClientMain.printBoard(latestGame, whitePerspective);
                    }
                }

                case NOTIFICATION ->
                        System.out.println(message.getMessage());

                case ERROR -> {
                    String error = message.getErrorMessage();
                    System.out.println("WebSocket error: " + error);

                    initialGame.completeExceptionally(
                            new IllegalStateException(error)
                    );
                }
            }
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            System.out.println("WebSocket error: " + error.getMessage());
            initialGame.completeExceptionally(error);
        }

        @Override
        public CompletionStage<?> onClose(
                WebSocket webSocket,
                int statusCode,
                String reason
        ) {
            if (!initialGame.isDone()) {
                initialGame.completeExceptionally(
                        new IllegalStateException(
                                "WebSocket closed before game loaded: " + reason
                        )
                );
            }

            return WebSocket.Listener.super.onClose(
                    webSocket,
                    statusCode,
                    reason
            );
        }
    }

    public void close() {
        if (webSocket != null) {
            webSocket.sendClose(
                    WebSocket.NORMAL_CLOSURE,
                    "Leaving game"
            );
        }
    }
}
