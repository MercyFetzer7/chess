package client;

import model.AuthData;
import model.GameData;

import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.HashSet;

import chess.ChessMove;
import chess.ChessPosition;
import chess.ChessGame;
import chess.ChessBoard;
import chess.ChessPiece;

public class ClientMain {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        ServerFacade facade = new ServerFacade(8080);

        boolean running = true;

        while (running) {
            System.out.println("\n♕ Welcome to 240 Chess ♕");
            System.out.println("1. Help");
            System.out.println("2. Quit");
            System.out.println("3. Login");
            System.out.println("4. Register");
            System.out.print("Choose an option: ");

            String choice = scanner.nextLine();

            switch (choice) {
                case "1" -> printWelcomeHelp();

                case "2" -> {
                    System.out.println("Goodbye");
                    running = false;
                }

                case "3" -> {
                    System.out.print("Username: ");
                    String username = scanner.nextLine();

                    System.out.print("Password: ");
                    String password = scanner.nextLine();

                    try {
                        AuthData auth = facade.login(username, password);
                        System.out.println("You successfully logged in!");
                        System.out.println("Welcome, " + auth.username() + "!");
                        postLoginMenu(scanner, facade, auth);
                    } catch (Exception e) {
                        System.out.println("Login failed. Please check your username and password.");
                    }
                }

                case "4" -> {
                    System.out.print("Choose a username: ");
                    String username = scanner.nextLine();

                    System.out.print("Choose a password: ");
                    String password = scanner.nextLine();

                    System.out.print("Enter your email: ");
                    String email = scanner.nextLine();

                    try {
                        AuthData auth = facade.register(username, password, email);
                        System.out.println("Registration successful!");
                        System.out.println("Welcome, " + auth.username() + "!");
                        postLoginMenu(scanner, facade, auth);
                    } catch (Exception e) {
                        System.out.println("Registration failed. Username may already be taken.");
                    }
                }

                default -> System.out.println("Invalid choice.");
            }
        }

        scanner.close();
    }

    private static void printWelcomeHelp() {
        System.out.println("\nAvailable Commands:");
        System.out.println("1. Help - Show available commands.");
        System.out.println("2. Quit - Exit the chess client.");
        System.out.println("3. Login - Log into your account.");
        System.out.println("4. Register - Create a new account.");
    }

    private static void postLoginMenu(
            Scanner scanner,
            ServerFacade facade,
            AuthData auth
    ) {
        boolean loggedIn = true;

        while (loggedIn) {
            System.out.println("\n♕ Chess Menu ♕");
            System.out.println("1. Help");
            System.out.println("2. Logout");
            System.out.println("3. Create Game");
            System.out.println("4. List Games");
            System.out.println("5. Play Game");
            System.out.println("6. Observe Game");
            System.out.print("Choose an option: ");

            String choice = scanner.nextLine();

            switch (choice) {
                case "1" -> printHelp();

                case "2" -> {
                    if (logout(facade, auth)) {
                        loggedIn = false;
                    }
                }

                case "3" -> createGame(scanner, facade, auth);

                case "4" -> listGames(facade, auth);

                case "5" -> playGame(scanner, facade, auth);

                case "6" -> observeGame(scanner, facade, auth);

                default -> System.out.println("Invalid choice.");
            }
        }
    }

    private static void printHelp() {
        System.out.println("\nAvailable Commands:");
        System.out.println("1. Help - Show available commands.");
        System.out.println("2. Logout - Log out of your account.");
        System.out.println("3. Create Game - Create a new chess game.");
        System.out.println("4. List Games - View available games.");
        System.out.println("5. Play Game - Join a game.");
        System.out.println("6. Observe Game - Watch a game.");
    }

    private static boolean logout(ServerFacade facade, AuthData auth) {
        try {
            facade.logout(auth.authToken());
            System.out.println("You successfully logged out!");
            return true;
        } catch (Exception e) {
            System.out.println("Logout failed. Please try again.");
            return false;
        }
    }

    private static void createGame(
            Scanner scanner,
            ServerFacade facade,
            AuthData auth
    ) {
        System.out.print("Enter a name for your game: ");
        String gameName = scanner.nextLine();

        try {
            facade.createGame(auth.authToken(), gameName);
            System.out.println("Game created successfully!");
        } catch (Exception e) {
            System.out.println("Could not create game. Please try again.");
        }
    }

    private static List<GameData> getGames(ServerFacade facade, AuthData auth) {
        try {
            return facade.listGames(auth.authToken());
        } catch (Exception e) {
            System.out.println("Could not retrieve games. Please try again.");
            return null;
        }
    }

    private static void listGames(ServerFacade facade, AuthData auth) {
        List<GameData> games = getGames(facade, auth);

        if (games == null) {
            return;
        }

        if (games.isEmpty()) {
            System.out.println("There are currently no games.");
            return;
        }

        System.out.println("\nAvailable Games:");

        for (int i = 0; i < games.size(); i++) {
            GameData game = games.get(i);

            String white = game.whiteUsername() == null
                    ? "Open" : game.whiteUsername();

            String black = game.blackUsername() == null
                    ? "Open" : game.blackUsername();

            System.out.println((i + 1) + ". " + game.gameName());
            System.out.println("   White: " + white);
            System.out.println("   Black: " + black);
        }
    }

    private static GameData selectGame(
            Scanner scanner,
            List<GameData> games
    ) {
        if (games == null || games.isEmpty()) {
            System.out.println("There are no games available.");
            return null;
        }

        System.out.println("\nAvailable Games:");

        for (int i = 0; i < games.size(); i++) {
            System.out.println((i + 1) + ". " + games.get(i).gameName());
        }

        System.out.print("Choose a game number: ");

        try {
            int choice = Integer.parseInt(scanner.nextLine());

            if (choice < 1 || choice > games.size()) {
                System.out.println("Invalid game number.");
                return null;
            }

            return games.get(choice - 1);

        } catch (NumberFormatException e) {
            System.out.println("Please enter a valid game number.");
            return null;
        }
    }

    private static void playGame(
            Scanner scanner,
            ServerFacade facade,
            AuthData auth
    ) {
        try {
            List<GameData> games = facade.listGames(auth.authToken());
            GameData selectedGame = selectGame(scanner, games);

            if (selectedGame == null) {
                return;
            }

            System.out.print("Choose a color (WHITE or BLACK): ");
            String color = scanner.nextLine().trim().toUpperCase();

            if (!color.equals("WHITE") && !color.equals("BLACK")) {
                System.out.println("Invalid color.");
                return;
            }

            facade.joinGame(
                    auth.authToken(),
                    selectedGame.gameID(),
                    color
            );

            WebSocketClient webSocketClient = new WebSocketClient(
                    auth.authToken(),
                    selectedGame.gameID(),
                    color.equals("WHITE")
            );

            // Connect and wait until the server sends the initial game.
            webSocketClient.connect().join();
            webSocketClient.getInitialGame().join();

            System.out.println("You successfully joined the game as " + color + "!");
            //printBoard(webSocketClient.getLatestGame(), color.equals("WHITE"));

            runGameCommands(scanner, webSocketClient, color);

        } catch (Exception e) {
            System.out.println("Could not join game. The selected spot may already be taken.");
        }
    }

    private static void observeGame(
            Scanner scanner,
            ServerFacade facade,
            AuthData auth
    ) {
        try {
            List<GameData> games = facade.listGames(auth.authToken());
            GameData selectedGame = selectGame(scanner, games);

            if (selectedGame == null) {
                return;
            }

            WebSocketClient webSocketClient = new WebSocketClient(
                    auth.authToken(),
                    selectedGame.gameID(),
                    true
            );

            webSocketClient.connect().join();
            webSocketClient.getInitialGame().join();

            System.out.println("You are now observing " + selectedGame.gameName() + "!");

            // OBSERVER mode allows viewing commands but not moves or resignation.
            runGameCommands(scanner, webSocketClient, "OBSERVER");

        } catch (Exception e) {
            System.out.println("Could not observe game. Please try again.");
        }
    }

    private static void runGameCommands(
            Scanner scanner,
            WebSocketClient webSocketClient,
            String color
    ) {
        boolean observer = color.equals("OBSERVER");

        System.out.println("\nGame commands: help | move | highlight | redraw | leave"
                + (observer ? "" : " | resign"));

        while (true) {
            System.out.print("\nEnter a command: \n");
            String moveInput = scanner.nextLine().trim();

            if (moveInput.equalsIgnoreCase("help")) {
                System.out.println("\nAvailable commands:");
                System.out.println("  help      - Show available commands");
                System.out.println("  move      - Enter a chess move");
                System.out.println("  highlight - Highlight legal moves for a piece");
                System.out.println("  redraw    - Redraw the chess board");
                System.out.println("  leave     - Leave the game");

                if (!observer) {
                    System.out.println("  resign    - Resign from the game");
                }
                continue;
            }

            if (moveInput.equalsIgnoreCase("redraw")) {
                webSocketClient.redraw();
                continue;
            }

            if (moveInput.equalsIgnoreCase("highlight")) {
                highlightLegalMoves(scanner, webSocketClient, color);
                continue;
            }

            if (moveInput.equalsIgnoreCase("leave")) {
                webSocketClient.leave();
                System.out.println("You left the game.");
                break;
            }

            if (moveInput.equalsIgnoreCase("resign")) {
                if (observer) {
                    System.out.println("Observers cannot resign.");
                    continue;
                }

                System.out.print("Are you sure you want to resign? (yes/no): ");
                String confirmation = scanner.nextLine().trim();

                if (confirmation.equalsIgnoreCase("yes")
                        || confirmation.equalsIgnoreCase("y")) {
                    webSocketClient.resign();
                    System.out.println("You resigned. You can still view the game or leave.");
                } else {
                    System.out.println("Resignation canceled.");
                }

                // Do not exit the gameplay loop after resigning.
                continue;
            }

            if (observer) {
                System.out.println("Observers cannot make moves.");
                continue;
            }

            if (moveInput.equalsIgnoreCase("move")) {
                if (!webSocketClient.isMyTurn()) {
                    System.out.println("It's your opponent's turn. Please wait.");
                    continue;
                }

                System.out.print("Enter your move (example: e2 e4): ");
                moveInput = scanner.nextLine().trim();
            } else if (!webSocketClient.isMyTurn()) {
                System.out.println("It's your opponent's turn. Please wait.");
                continue;
            }

            try {
                String[] positions = moveInput.split("\\s+");

                if (positions.length != 2) {
                    System.out.println("Invalid move format. Enter two positions, like e2 e4.");
                    continue;
                }

                ChessPosition start = parsePosition(positions[0]);
                ChessPosition end = parsePosition(positions[1]);

                ChessMove move = new ChessMove(start, end, null);
                webSocketClient.makeMove(move);

            } catch (Exception e) {
                System.out.println("Invalid move. Enter two positions, like e2 e4.");
            }
        }
    }

    private static void highlightLegalMoves(
            Scanner scanner,
            WebSocketClient webSocketClient,
            String color
    ) {
        System.out.print("Enter the piece position (example: e2): ");
        String positionInput = scanner.nextLine().trim();

        try {
            ChessGame currentGame = webSocketClient.getLatestGame();

            if (currentGame == null) {
                System.out.println("Game state is not available yet.");
                return;
            }

            ChessPosition startPosition = parsePosition(positionInput);

            Set<ChessPosition> legalMoves =
                    getLegalMovePositions(currentGame, startPosition);

            if (legalMoves.isEmpty()) {
                System.out.println("That piece has no legal moves.");
                return;
            }

            // Include the selected piece's square in the highlights.
            legalMoves.add(startPosition);

            boolean whitePerspective = !color.equals("BLACK");
            printBoard(currentGame, whitePerspective, legalMoves);

        } catch (Exception e) {
            System.out.println("Invalid position. Enter a position like e2.");
        }
    }

    static void printBoard(ChessGame game, boolean whitePerspective) {
        printBoard(game, whitePerspective, Set.of());
    }

    static void printBoard(
            ChessGame game,
            boolean whitePerspective,
            Set<ChessPosition> highlightedSquares
    ) {
        ChessBoard board = game.getBoard();

        System.out.println();

        for (int row = 0; row < 8; row++) {
            int displayRow = whitePerspective ? row : 7 - row;

            System.out.print((8 - displayRow) + " ");

            for (int col = 0; col < 8; col++) {
                int displayCol = whitePerspective ? col : 7 - col;

                ChessPosition position =
                        new ChessPosition(8 - displayRow, displayCol + 1);

                ChessPiece piece = board.getPiece(position);

                boolean lightSquare = (displayRow + displayCol) % 2 == 0;
                boolean highlighted = highlightedSquares.contains(position);

                String background;

                if (highlighted) {
                    background = "\u001B[48;5;117m";
                } else {
                    background = lightSquare
                            ? "\u001B[48;5;183m"
                            : "\u001B[48;5;55m";
                }

                if (piece == null) {
                    System.out.print(background + "   \u001B[0m");
                } else {
                    String symbol = switch (piece.getPieceType()) {
                        case KING -> "K";
                        case QUEEN -> "Q";
                        case ROOK -> "R";
                        case BISHOP -> "B";
                        case KNIGHT -> "N";
                        case PAWN -> "P";
                    };

                    if (piece.getTeamColor() == ChessGame.TeamColor.BLACK) {
                        symbol = symbol.toLowerCase();
                    }

                    String foreground =
                            piece.getTeamColor() == ChessGame.TeamColor.WHITE
                                    ? "\u001B[97m"
                                    : "\u001B[30m";

                    System.out.print(
                            background + foreground + " " + symbol + " \u001B[0m"
                    );
                }
            }

            System.out.println();
        }

        if (whitePerspective) {
            System.out.println("   a  b  c  d  e  f  g  h");
        } else {
            System.out.println("   h  g  f  e  d  c  b  a");
        }

        System.out.println();
    }

    private static Set<ChessPosition> getLegalMovePositions(
            ChessGame game,
            ChessPosition startPosition
    ) {
        Set<ChessPosition> legalMoves = new HashSet<>();

        ChessPiece piece = game.getBoard().getPiece(startPosition);

        if (piece == null) {
            return legalMoves;
        }

        for (ChessMove move : game.validMoves(startPosition)) {
            legalMoves.add(move.getEndPosition());
        }

        return legalMoves;
    }

    private static ChessPosition parsePosition(String position) {
        if (position == null || !position.matches("[a-h][1-8]")) {
            throw new IllegalArgumentException("Invalid position");
        }

        int column = position.charAt(0) - 'a' + 1;
        int row = Character.getNumericValue(position.charAt(1));

        return new ChessPosition(row, column);
    }
}

