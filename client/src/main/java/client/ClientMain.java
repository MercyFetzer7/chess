package client;

import model.AuthData;
import model.GameData;

import java.util.List;
import java.util.Scanner;

import chess.ChessMove;
import chess.ChessPosition;

public class ClientMain {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        ServerFacade facade = new ServerFacade(8080);

        boolean running = true;

        while (running) {
            System.out.println("♕ Welcome to 240 Chess ♕");
            System.out.println("1. Help");
            System.out.println("2. Quit");
            System.out.println("3. Login");
            System.out.println("4. Register");

            System.out.print("Choose an option: ");
            String choice = scanner.nextLine();

            if (choice.equals("1")) {
                System.out.println("You selected: Help \n");
                System.out.println("1. Help - Show available commands.");
                System.out.println("2. Quit - Exit the chess client.");
                System.out.println("3. Login - Log into your account.");
                System.out.println("4. Register - Create a new account. \n");
            } else if (choice.equals("2")) {
                System.out.println("Goodbye");
                running = false;
            } else if (choice.equals("3")) {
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
            } else if (choice.equals("4")) {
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
            } else {
                System.out.println("Invalid choice.\n");
            }
        }
    }

    private static void postLoginMenu(Scanner scanner, ServerFacade facade, AuthData auth) {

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
                case "1":
                    printHelp();
                    break;

                case "2":
                    loggedIn = !logout(facade, auth);
                    break;

                case "3":
                    createGame(scanner, facade, auth);
                    break;

                case "4":
                    listGames(facade, auth);
                    break;

                case "5":
                    playGame(scanner, facade, auth);
                    break;

                case "6":
                    observeGame(scanner, facade, auth);
                    break;

                default:
                    System.out.println("Invalid choice.");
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

    private static void createGame(Scanner scanner, ServerFacade facade, AuthData auth) {
        System.out.print("Enter a name for your game: ");
        String gameName = scanner.nextLine();

        try {
            facade.createGame(auth.authToken(), gameName);
            System.out.println("Game created successfully!");
        } catch (Exception e) {
            System.out.println("Could not create game. Please try again.");
        }
    }

    private static void listGames(ServerFacade facade, AuthData auth) {
        try {
            List<GameData> games = facade.listGames(auth.authToken());

            if (games.isEmpty()) {
                System.out.println("There are currently no games.");
            } else {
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

        } catch (Exception e) {
            System.out.println("Could not retrieve games. Please try again.");
        }
    }

    private static void playGame(Scanner scanner, ServerFacade facade, AuthData auth) {
        try {
            List<GameData> games = facade.listGames(auth.authToken());

            if (games.isEmpty()) {
                System.out.println("There are no games to join.");
                return;
            }

            System.out.println("\nAvailable Games:");

            for (int i = 0; i < games.size(); i++) {
                System.out.println((i + 1) + ". " + games.get(i).gameName());
            }

            System.out.print("Choose a game number: ");
            int gameChoice = Integer.parseInt(scanner.nextLine());

            if (gameChoice < 1 || gameChoice > games.size()) {
                System.out.println("Invalid game number.");
                return;
            }

            GameData selectedGame = games.get(gameChoice - 1);

            System.out.print("Choose a color (WHITE or BLACK): ");
            String color = scanner.nextLine().toUpperCase();

            if (!color.equals("WHITE") && !color.equals("BLACK")) {
                System.out.println("Invalid color.");
                return;
            }

            facade.joinGame(auth.authToken(), selectedGame.gameID(), color);

            WebSocketClient webSocketClient =
                    new WebSocketClient(
                            auth.authToken(),
                            selectedGame.gameID(),
                            color.equals("WHITE")
                    );

            webSocketClient.connect().join();

            System.out.println("You successfully joined the game!");
            printBoard(selectedGame.game(), color.equals("WHITE"));

            System.out.println("\nGame commands: help | move | highlight | redraw | leave | resign");

            while (true) {
                System.out.print("Enter a command: ");
                String moveInput = scanner.nextLine().trim();

                if (moveInput.equalsIgnoreCase("help")) {
                    System.out.println("\nAvailable commands:");
                    System.out.println("  help   - Show available commands");
                    System.out.println("  move   - Show how to enter a chess move");
                    System.out.println("  highlight - Highlight legal moves for a piece");
                    System.out.println("  redraw   - Redraws the chess board ");
                    System.out.println("  leave  - Leave the game");
                    System.out.println("  resign - Resign from the game");
                    continue;
                }

                if (moveInput.equalsIgnoreCase("highlight")) {
                    System.out.print("Enter the piece position (example: e2): ");
                    String positionInput = scanner.nextLine().trim();

                    try {
                        chess.ChessGame currentGame = webSocketClient.getLatestGame();

                        if (currentGame == null) {
                            System.out.println("Game state is not available yet.");
                            continue;
                        }

                        chess.ChessPosition startPosition = parsePosition(positionInput);

                        java.util.Set<chess.ChessPosition> legalMoves =
                                getLegalMovePositions(currentGame, startPosition);

                        if (legalMoves.isEmpty()) {
                            System.out.println("That piece has no legal moves.");
                        } else {
                            printBoard(currentGame, color.equals("WHITE"), legalMoves);
                        }

                    } catch (Exception e) {
                        System.out.println("Invalid position. Enter a position like e2.");
                    }

                    continue;
                }

                if (moveInput.equalsIgnoreCase("redraw")) {
                    webSocketClient.redraw();
                    continue;
                }

                if (moveInput.equalsIgnoreCase("move")) {
                    if (!webSocketClient.isMyTurn()) {
                        System.out.println("It's your opponent's turn. Please wait.");
                        continue;
                    }

                    webSocketClient.redraw();
                    moveInput = scanner.nextLine().trim();
                }

                if (moveInput.equalsIgnoreCase("leave")) {
                    webSocketClient.leave();
                    System.out.println("You left the game.");
                    break;
                }

                if (moveInput.equalsIgnoreCase("resign")) {
                    System.out.print("Are you sure you want to resign? (yes/no): ");
                    String confirmation = scanner.nextLine().trim();

                    if (confirmation.equalsIgnoreCase("yes")
                            || confirmation.equalsIgnoreCase("y")) {
                        webSocketClient.resign();
                        System.out.println("You resigned.");
                        break;
                    }

                    System.out.println("Resignation canceled.");
                    continue;
                }

                try {
                    String[] positions = moveInput.split("\\s+");

                    if (positions.length != 2) {
                        System.out.println("Invalid move format. Type 'move' for an example.");
                        continue;
                    }

                    ChessPosition start = parsePosition(positions[0]);
                    ChessPosition end = parsePosition(positions[1]);

                    ChessMove move = new ChessMove(start, end, null);
                    webSocketClient.makeMove(move);

                } catch (Exception e) {
                    System.out.println("Invalid move. Type 'move' for an example.");
                }
            }

        } catch (NumberFormatException e) {
            System.out.println("Please enter a valid game number.");
        } catch (Exception e) {
            System.out.println("Could not join game. The selected spot may already be taken.");
        }
    }

    private static void observeGame(Scanner scanner, ServerFacade facade, AuthData auth) {
        try {
            List<GameData> games = facade.listGames(auth.authToken());

            if (games.isEmpty()) {
                System.out.println("There are no games to observe.");
                return;
            }

            System.out.println("\nAvailable Games:");

            for (int i = 0; i < games.size(); i++) {
                System.out.println((i + 1) + ". " + games.get(i).gameName());
            }

            System.out.print("Choose a game number: ");
            int gameChoice = Integer.parseInt(scanner.nextLine());

            if (gameChoice < 1 || gameChoice > games.size()) {
                System.out.println("Invalid game number.");
                return;
            }

            GameData selectedGame = games.get(gameChoice - 1);

            WebSocketClient webSocketClient =
                    new WebSocketClient(auth.authToken(), selectedGame.gameID(), true);
            webSocketClient.connect().join();

            System.out.println("You are now observing " + selectedGame.gameName() + "!");
            printBoard(selectedGame.game(), true);

            System.out.println("Press Enter to leave the game.");
            scanner.nextLine();
            webSocketClient.leave();
            System.out.println("You left the game.");

        } catch (NumberFormatException e) {
            System.out.println("Please enter a valid game number.");
        } catch (Exception e) {
            System.out.println("Could not observe game. Please try again.");
        }
    }

    static void printBoard(chess.ChessGame game, boolean whitePerspective) {
        printBoard(game, whitePerspective, java.util.Set.of());
    }

    static void printBoard(
            chess.ChessGame game,
            boolean whitePerspective,
            java.util.Set<chess.ChessPosition> highlightedSquares
    ) {
        chess.ChessBoard board = game.getBoard();

        System.out.println();

        for (int row = 0; row < 8; row++) {
            int displayRow = whitePerspective ? row : 7 - row;

            System.out.print((8 - displayRow) + " ");

            for (int col = 0; col < 8; col++) {
                int displayCol = whitePerspective ? col : 7 - col;

                chess.ChessPosition position =
                        new chess.ChessPosition(8 - displayRow, displayCol + 1);

                chess.ChessPiece piece = board.getPiece(position);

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

                    if (piece.getTeamColor() == chess.ChessGame.TeamColor.BLACK) {
                        symbol = symbol.toLowerCase();
                    }

                    String foreground =
                            piece.getTeamColor() == chess.ChessGame.TeamColor.WHITE
                                    ? "\u001B[97m"
                                    : "\u001B[30m";

                    System.out.print(background + foreground + " " + symbol + " \u001B[0m");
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

    private static java.util.Set<chess.ChessPosition> getLegalMovePositions(
            chess.ChessGame game,
            chess.ChessPosition startPosition
    ) {
        java.util.Set<chess.ChessPosition> legalMoves = new java.util.HashSet<>();

        chess.ChessPiece piece = game.getBoard().getPiece(startPosition);

        if (piece == null) {
            return legalMoves;
        }

        for (int row = 1; row <= 8; row++) {
            for (int col = 1; col <= 8; col++) {
                chess.ChessPosition endPosition =
                        new chess.ChessPosition(row, col);

                chess.ChessMove move =
                        new chess.ChessMove(startPosition, endPosition, null);

                try {
                    game.validMoves(startPosition);

                    // Add the destination if it is a legal move.
                    if (game.validMoves(startPosition).contains(move)) {
                        legalMoves.add(endPosition);
                    }
                } catch (Exception ignored) {
                    return legalMoves;
                }
            }
        }

        return legalMoves;
    }

    private static ChessPosition parsePosition(String position) {
        if (!position.matches("[a-h][1-8]")) {
            throw new IllegalArgumentException("Invalid position");
        }

        int column = position.charAt(0) - 'a' + 1;
        int row = Character.getNumericValue(position.charAt(1));

        return new ChessPosition(row, column);
    }
}
