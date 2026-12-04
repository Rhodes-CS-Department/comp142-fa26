package hearts;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Shows and animates a game of Hearts: the four hands, the trick, each
 * player's penalty cards, and a running score sheet.
 *
 * <p>Seats are 0 (bottom), 1 (left), 2 (top), and 3 (right). The Engine
 * calls the event methods (startRound, cardPlayed, trickWon, ...) as the
 * game happens; each one animates the change and then pauses according to
 * the current {@link Pace}.
 *
 * <p>Based on Kim's Swing version of this class. Swing owns all of the
 * drawing state below; the game runs on its own thread and hands changes
 * to Swing with onSwingThread, so mouse clicks keep working while the
 * game waits for a human player.
 */
public class GUI {
    public static final int BOTTOM = 0;
    public static final int LEFT = 1;
    public static final int TOP = 2;
    public static final int RIGHT = 3;

    // Everything is drawn in these coordinates and then scaled to fit the
    // window, so the game looks the same on a laptop or a projector.
    private static final int BOARD_WIDTH = 1200;
    private static final int BOARD_HEIGHT = 760;
    private static final int TABLE_WIDTH = 840; // the score sheet fills the rest
    private static final int CENTER_X = TABLE_WIDTH / 2;
    private static final int CENTER_Y = 390;
    private static final int CARD_WIDTH = 60;
    private static final int CARD_HEIGHT = 90;
    private static final int MINI_WIDTH = 22;
    private static final int MINI_HEIGHT = 32;
    private static final int LIFT = 18;
    private static final int FRAME_MS = 15;

    private static final Color TABLE_GREEN = new Color(0, 105, 65);
    private static final Color PANEL_GREEN = new Color(0, 63, 43);
    private static final Color GOLD = new Color(255, 190, 47);
    private static final Color CARD_RED = new Color(190, 25, 43);
    private static final Color SOFT_WHITE = new Color(235, 245, 238);
    private static final Color DIM_WHITE = new Color(170, 200, 185);
    private static final Color[] SEAT_COLORS = {
        new Color(100, 181, 246), new Color(255, 183, 77),
        new Color(244, 143, 177), new Color(179, 157, 219)
    };
    private static final String FONT = Font.SANS_SERIF;
    private static final Card QUEEN_OF_SPADES = new Card(12, Suit.SPADES);

    // ---- Drawing state. Only touched on the Swing thread. ----
    private final Board board;
    private JLabel status;
    private JButton passButton;
    private final String[] names = {"Player 0", "Player 1", "Player 2", "Player 3"};
    private final boolean[] faceUp = {true, true, true, true};
    private List<List<Card>> hands = emptyHands();
    private final Card[] trick = new Card[4];  // indexed by seat
    private int turnSeat = -1;
    private int winnerSeat = -1;
    private final List<List<Card>> taken = emptyHands(); // penalty cards won
    private int[] roundPoints = new int[4];
    private int[] totals = new int[4];
    private final List<int[]> history = new ArrayList<>();
    private final List<Integer> moonShooters = new ArrayList<>();
    private final List<String> highlights = new ArrayList<>();
    private final Set<Card> lifted = new HashSet<>();
    private final List<Flyer> flyers = new ArrayList<>();
    private double flyProgress;
    private String callout;
    private Banner banner;
    private int roundNumber = -1;
    private String passText = "";
    private int moonWatch = -1;
    private boolean heartsBroken;
    private boolean[] winners;
    private String gameTitle;       // e.g. "Game 2 of 3"; null for a single game
    private int gameNumber;
    private double[] seriesWins;    // game wins so far in a series, or null

    // ---- Human input state (Swing thread). ----
    private int choosingSeat = -1;
    private GameState playState;
    private CompletableFuture<Card[]> pendingChoice;
    private final List<Card> selected = new ArrayList<>(3);
    private int hovered = -1;

    // ---- Pacing (game thread). ----
    private Pace firstPace = Pace.WATCH;
    private int firstRounds = Integer.MAX_VALUE;
    private Pace laterPace = Pace.WATCH;
    private long lastEventEnd = System.nanoTime();

    /** A card sliding from one place to another. */
    private static class Flyer {
        final Card card;
        final double fromX, fromY, toX, toY;
        final boolean shrink;
        final boolean isFaceUp;

        Flyer(Card card, Point from, Point to, boolean shrink, boolean isFaceUp) {
            this.card = card;
            this.fromX = from.x;
            this.fromY = from.y;
            this.toX = to.x;
            this.toY = to.y;
            this.shrink = shrink;
            this.isFaceUp = isFaceUp;
        }
    }

    /** A message box over the middle of the table. */
    private static class Banner {
        final String title;
        final List<String> lines;
        final Color titleColor;

        Banner(String title, List<String> lines, Color titleColor) {
            this.title = title;
            this.lines = lines;
            this.titleColor = titleColor;
        }
    }

    public GUI() {
        this(true);
    }

    /** With showWindow false, nothing appears on screen; see snapshot(). */
    GUI(boolean showWindow) {
        board = new Board();
        onSwingThread(() -> createWindow(showWindow));
    }

    /** Draws the board into an image, for testing the layout offscreen. */
    java.awt.image.BufferedImage snapshot(int width, int height) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        onSwingThread(() -> {
            board.setSize(width, height);
            Graphics2D g = image.createGraphics();
            board.paint(g);
            g.dispose();
        });
        return image;
    }

    private void createWindow(boolean showWindow) {
        status = new JLabel(" ", SwingConstants.CENTER);
        status.setForeground(Color.WHITE);
        status.setFont(new Font(FONT, Font.PLAIN, 15));
        passButton = new JButton("Pass 3 cards");
        passButton.setVisible(false);
        passButton.addActionListener(event -> {
            if (pendingChoice != null && playState == null && selected.size() == 3) {
                finishChoice(selected.toArray(new Card[0]));
            }
        });

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.setBackground(PANEL_GREEN);
        controls.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        controls.add(status, BorderLayout.CENTER);
        controls.add(passButton, BorderLayout.EAST);
        if (!showWindow) {
            return;
        }

        // Start as large as fits comfortably on the screen.
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        double scale = Math.min(screen.width * 0.95 / BOARD_WIDTH,
                (screen.height * 0.88 - 50) / BOARD_HEIGHT);
        scale = Math.max(0.6, Math.min(2.0, scale));
        board.setPreferredSize(new Dimension((int) (BOARD_WIDTH * scale),
                (int) (BOARD_HEIGHT * scale)));

        JFrame window = new JFrame("Hearts");
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.add(board, BorderLayout.CENTER);
        window.add(controls, BorderLayout.SOUTH);
        window.pack();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    // =====================================================================
    // Settings
    // =====================================================================

    /** Chooses whether a player's hand shows card faces or card backs. */
    public void setHandFaceUp(int player, boolean isFaceUp) {
        if (player < 0 || player >= 4) {
            throw new IllegalArgumentException("player must be from 0 to 3");
        }
        onSwingThread(() -> {
            faceUp[player] = isFaceUp;
            board.repaint();
        });
    }

    /** Sets the names shown for each seat. */
    public void setPlayerNames(String[] playerNames) {
        onSwingThread(() -> {
            for (int i = 0; i < 4; i++) {
                names[i] = playerNames[i];
            }
            board.repaint();
        });
    }

    /** Plays every round at the same pace. */
    public void setPace(Pace pace) {
        setPace(pace, Integer.MAX_VALUE, pace);
    }

    /**
     * Plays the first `rounds` rounds at firstPace and the rest at
     * laterPace. If laterPace is FAST, rounds with a moon shot in progress
     * slow down to SUSPENSE.
     */
    public void setPace(Pace firstPace, int rounds, Pace laterPace) {
        this.firstPace = firstPace;
        this.firstRounds = rounds;
        this.laterPace = laterPace;
    }

    private Pace pace() {
        Pace base = roundNumber < firstRounds ? firstPace : laterPace;
        if (base == Pace.FAST && moonWatch >= 0) {
            return Pace.SUSPENSE;
        }
        return base;
    }

    /** Waits for the given number of milliseconds. */
    public void pause(int milliseconds) {
        if (milliseconds <= 0) {
            return;
        }
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Game thread interrupted", e);
        }
    }

    // =====================================================================
    // Series events, called by Match between games
    // =====================================================================

    /**
     * Starts a new game of a series: clears the score sheet and shows the
     * game number. winsSoFar holds each seat's game wins so far.
     */
    public void startGame(int game, int games, double[] winsSoFar) {
        String title = "Game " + (game + 1) + " of " + games;
        onSwingThread(() -> {
            gameNumber = game;
            gameTitle = title;
            seriesWins = winsSoFar.clone();
            history.clear();
            moonShooters.clear();
            totals = new int[4];
            roundPoints = new int[4];
            roundNumber = -1;
            winners = null;
            passText = "";
            banner = new Banner(title, List.of("Everyone starts again at 0"), Color.WHITE);
            board.repaint();
        });
        pause(pace().roundStart + 1000);
        markEventEnd();
    }

    /** Updates the series wins shown under the scores. */
    public void showSeriesWins(double[] winsSoFar) {
        onSwingThread(() -> {
            seriesWins = winsSoFar.clone();
            board.repaint();
        });
    }

    /** Shows the series result; it stays on screen. */
    public void seriesOver(String title, List<String> lines) {
        onSwingThread(() -> {
            banner = new Banner(title, lines, GOLD);
            status.setText("Series over.");
            board.repaint();
        });
    }

    // =====================================================================
    // Game events, called by the Engine on the game thread
    // =====================================================================

    /** A new round: shows the fresh hands and a "Round N" banner. */
    public void startRound(int round, int passOffset, List<List<Card>> newHands,
            int[] scores) {
        String passing = passOffset == 1 ? "Passing left"
                : passOffset == 3 ? "Passing right"
                : passOffset == 2 ? "Passing across" : "No passing this round";
        onSwingThread(() -> {
            roundNumber = round;
            passText = passing;
            hands = copyHands(newHands);
            Arrays.fill(trick, null);
            for (List<Card> pile : taken) {
                pile.clear();
            }
            roundPoints = new int[4];
            totals = scores.clone();
            moonWatch = -1;
            heartsBroken = false;
            winnerSeat = -1;
            turnSeat = -1;
            lifted.clear();
            status.setText("Round " + (round + 1) + " · " + passing);
            banner = new Banner("Round " + (round + 1), List.of(passing), Color.WHITE);
            board.repaint();
        });
        pause(pace().roundStart);
        onSwingThread(() -> {
            banner = null;
            board.repaint();
        });
        markEventEnd();
    }

    /**
     * Shows every player's three passed cards, slides them to their new
     * owners, and then highlights what each player received.
     */
    public void showPass(Card[][] passed, int passOffset, List<List<Card>> newHands) {
        onSwingThread(() -> {
            turnSeat = -1;
            for (Card[] cards : passed) {
                lifted.addAll(Arrays.asList(cards));
            }
            callout = passText;
            board.repaint();
        });
        pause(pace().passShow);

        onSwingThread(() -> {
            flyers.clear();
            for (int seat = 0; seat < 4; seat++) {
                int to = (seat + passOffset) % 4;
                List<Card> hand = hands.get(seat);
                for (int i = 0; i < passed[seat].length; i++) {
                    Card card = passed[seat][i];
                    Point from = cardPosition(seat, hand.indexOf(card), hand.size());
                    Point target = cardPosition(to, 4 + 2 * i, 13);
                    flyers.add(new Flyer(card, from, target, false,
                            faceUp[seat] || faceUp[to]));
                }
            }
            for (int seat = 0; seat < 4; seat++) {
                hands.get(seat).removeAll(Arrays.asList(passed[seat]));
            }
        });
        animate(pace().passMove);

        onSwingThread(() -> {
            flyers.clear();
            hands = copyHands(newHands);
            callout = null;
            board.repaint();
        });
        pause(pace().passReceived);
        onSwingThread(() -> {
            lifted.clear();
            board.repaint();
        });
        markEventEnd();
    }

    /** Marks whose turn it is. */
    public void showTurn(int seat) {
        onSwingThread(() -> {
            turnSeat = seat;
            board.repaint();
        });
    }

    /** Slides a played card from its owner's hand onto the table. */
    public void cardPlayed(int seat, Card card, List<Card> currentTrick) {
        // Time the player spent thinking counts toward this card's pause.
        long thinkingMs = (System.nanoTime() - lastEventEnd) / 1_000_000;
        boolean trickDone = currentTrick.size() == 4;
        onSwingThread(() -> {
            List<Card> hand = hands.get(seat);
            int index = hand.indexOf(card);
            Point from = index >= 0 ? cardPosition(seat, index, hand.size())
                    : trickPosition(seat);
            hand.remove(card);
            flyers.clear();
            flyers.add(new Flyer(card, from, trickPosition(seat), false, true));
            turnSeat = -1;
        });
        animate(pace().cardSlide);

        boolean isQueen = card.equals(QUEEN_OF_SPADES);
        boolean firstHeart = card.getSuit() == Suit.HEARTS && !heartsBroken;
        onSwingThread(() -> {
            flyers.clear();
            trick[seat] = card;
            if (firstHeart) {
                heartsBroken = true;
            }
            if (isQueen) {
                callout = "Queen of spades!";
            } else if (firstHeart) {
                callout = "Hearts broken";
            }
            if (!trickDone) {
                turnSeat = (seat + 1) % 4;
            }
            board.repaint();
        });
        int hold = (int) Math.max(0, pace().cardHold - thinkingMs);
        if (isQueen) {
            hold += pace().callout;
        } else if (firstHeart) {
            hold += pace().callout / 2;
        }
        pause(hold);
        if (isQueen || firstHeart) {
            onSwingThread(() -> {
                callout = null;
                board.repaint();
            });
        }
        markEventEnd();
    }

    /**
     * Highlights the winning card, then slides the trick to the winner and
     * adds any penalty cards to their pile. pointsSoFar includes this trick.
     */
    public void trickWon(List<Card> finishedTrick, int winner, int[] pointsSoFar) {
        int points = Rules.trickPoint(finishedTrick);
        boolean hasQueen = finishedTrick.contains(QUEEN_OF_SPADES);
        onSwingThread(() -> {
            winnerSeat = winner;
            board.repaint();
        });
        pause(points > 0 ? pace().pointsTrickPause : pace().trickPause);

        if (hasQueen) {
            onSwingThread(() -> {
                callout = names[winner] + " takes the queen (+13)";
                highlights.add(tag() + names[winner] + " took the queen");
                board.repaint();
            });
            pause(pace().callout);
        }

        onSwingThread(() -> {
            callout = null;
            flyers.clear();
            Rectangle plate = plateBounds(winner);
            Point target = new Point(plate.x + plate.width / 2 - CARD_WIDTH / 2,
                    plate.y + plate.height / 2 - CARD_HEIGHT / 2);
            for (int seat = 0; seat < 4; seat++) {
                if (trick[seat] != null) {
                    flyers.add(new Flyer(trick[seat], trickPosition(seat), target,
                            true, true));
                }
            }
            Arrays.fill(trick, null);
            winnerSeat = -1;
        });
        animate(pace().trickSweep);

        onSwingThread(() -> {
            flyers.clear();
            for (Card card : finishedTrick) {
                if (Rules.trickPoint(List.of(card)) > 0) {
                    taken.get(winner).add(card);
                }
            }
            sortPenaltyCards(taken.get(winner));
            roundPoints = pointsSoFar.clone();
            turnSeat = winner;
            board.repaint();
        });
        checkForMoonShot(pointsSoFar);
        markEventEnd();
    }

    /**
     * Calls out a likely moon shot when one player has every point taken so
     * far and plenty of them, and calls it off when someone else scores.
     */
    private void checkForMoonShot(int[] pointsSoFar) {
        int total = 0;
        int holder = -1;
        int playersWithPoints = 0;
        for (int seat = 0; seat < 4; seat++) {
            total += pointsSoFar[seat];
            if (pointsSoFar[seat] > 0) {
                holder = seat;
                playersWithPoints++;
            }
        }
        boolean attempt = playersWithPoints == 1 && total >= 17 && total < 26;
        if (attempt && moonWatch != holder) {
            int shooter = holder;
            onSwingThread(() -> {
                moonWatch = shooter;
                callout = names[shooter] + " is going for the moon!";
                board.repaint();
            });
            pause(pace().callout);
        } else if (!attempt && moonWatch >= 0 && playersWithPoints > 1) {
            onSwingThread(() -> {
                callout = "Moon shot stopped!";
                highlights.add(tag() + names[moonWatch] + "'s moon shot stopped");
                moonWatch = -1;
                board.repaint();
            });
            pause(pace().callout);
        } else {
            return;
        }
        onSwingThread(() -> {
            callout = null;
            board.repaint();
        });
    }

    /**
     * Ends a round. rawPoints are the points taken; finalPoints are after
     * the shoot-the-moon rule; newTotals include this round.
     */
    public void roundOver(int[] rawPoints, int[] finalPoints, int shooter, int[] newTotals) {
        if (shooter >= 0) {
            onSwingThread(() -> {
                banner = new Banner(names[shooter] + " shot the moon!",
                        List.of("They took all 26 points, so they score 0",
                                "and everyone else scores 26."), GOLD);
                highlights.add(tag() + names[shooter] + " shot the moon!");
                board.repaint();
            });
            pause(pace().moon);
        }

        onSwingThread(() -> {
            history.add(finalPoints.clone());
            moonShooters.add(shooter);
            totals = newTotals.clone();
            roundPoints = new int[4];
            moonWatch = -1;
            turnSeat = -1;
            List<String> lines = new ArrayList<>();
            for (int seat = 0; seat < 4; seat++) {
                lines.add(names[seat] + ":  +" + finalPoints[seat] + "  →  "
                        + newTotals[seat]);
            }
            banner = new Banner("End of round " + (roundNumber + 1), lines, Color.WHITE);
            board.repaint();
        });
        pause(pace().roundEnd);
        onSwingThread(() -> {
            banner = null;
            board.repaint();
        });
        markEventEnd();
    }

    /** Shows the final standings; they stay on screen. */
    public void gameOver(int[] finalScores, boolean[] isWinner) {
        onSwingThread(() -> {
            winners = isWinner.clone();
            Integer[] order = {0, 1, 2, 3};
            Arrays.sort(order, (a, b) -> finalScores[a] - finalScores[b]);
            List<String> lines = new ArrayList<>();
            for (int seat : order) {
                lines.add((isWinner[seat] ? "★ " : "") + names[seat] + ":  "
                        + finalScores[seat]);
            }
            List<String> winnerNames = new ArrayList<>();
            for (int seat = 0; seat < 4; seat++) {
                if (isWinner[seat]) {
                    winnerNames.add(names[seat]);
                }
            }
            String title = winnerNames.isEmpty() ? "Game over"
                    : String.join(" & ", winnerNames) + " wins!";
            banner = new Banner(title, lines, GOLD);
            status.setText("Game over.");
            board.repaint();
        });
    }

    /** Shows a message in the status bar. */
    public void showMessage(String message) {
        onSwingThread(() -> status.setText(message));
    }

    // =====================================================================
    // Human input (Kim's click-to-play, for any seat)
    // =====================================================================

    /** Waits for the human in the given seat to click a legal card. */
    Card choosePlay(int seat, GameState state) {
        return waitForChoice(seat, state)[0];
    }

    /** Waits for the human in the given seat to choose three cards. */
    Card[] choosePass(int seat) {
        return waitForChoice(seat, null);
    }

    private Card[] waitForChoice(int seat, GameState state) {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Run the game outside the Swing event thread");
        }
        CompletableFuture<Card[]> choice = new CompletableFuture<>();
        onSwingThread(() -> {
            pendingChoice = choice;
            choosingSeat = seat;
            playState = state;
            turnSeat = seat;
            if (state == null) {
                updatePassPrompt();
                passButton.setVisible(true);
            } else {
                status.setText(names[seat] + ": click a card to play it.");
            }
            board.repaint();
        });
        // Only the game thread waits here. Swing can still draw and handle clicks.
        Card[] result = choice.join();
        markEventEnd();
        return result;
    }

    private void cardClicked(Card card) {
        List<Card> hand = hands.get(choosingSeat);
        if (playState == null) {
            if (!selected.remove(card) && selected.size() < 3) {
                selected.add(card);
            }
            updatePassPrompt();
            board.repaint();
        } else if (Rules.playValid(playState, hand, card)) {
            finishChoice(new Card[]{card});
        } else if (playState.getLeadingSuit() == null) {
            status.setText("Lead with the 2 of clubs.");
        } else {
            String suit = playState.getLeadingSuit().name().toLowerCase(Locale.ROOT);
            status.setText("Follow " + suit + " if you can.");
        }
    }

    private void updatePassPrompt() {
        status.setText(names[choosingSeat] + ": choose 3 cards to pass ("
                + selected.size() + " of 3 selected). " + passText + ".");
        passButton.setEnabled(selected.size() == 3);
    }

    private void finishChoice(Card[] cards) {
        CompletableFuture<Card[]> choice = pendingChoice;
        pendingChoice = null;
        playState = null;
        choosingSeat = -1;
        hovered = -1;
        selected.clear();
        passButton.setVisible(false);
        status.setText(" ");
        board.repaint();
        choice.complete(cards);
    }

    // =====================================================================
    // Animation helpers
    // =====================================================================

    /** Moves the flyers from start to finish over the given time. */
    private void animate(int milliseconds) {
        long start = System.nanoTime();
        double t = 0;
        while (t < 1) {
            t = milliseconds <= 0 ? 1
                    : Math.min(1, (System.nanoTime() - start) / 1e6 / milliseconds);
            double progress = t;
            onSwingThread(() -> {
                flyProgress = progress;
                board.repaint();
            });
            if (t < 1) {
                pause(FRAME_MS);
            }
        }
    }

    /** The start of a highlight: "R3: ", or "G2 R3: " in a series. */
    private String tag() {
        String round = "R" + (roundNumber + 1) + ": ";
        return gameTitle == null ? round : "G" + (gameNumber + 1) + " " + round;
    }

    private void markEventEnd() {
        lastEventEnd = System.nanoTime();
    }

    private static void onSwingThread(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Game thread interrupted", e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Could not update the Hearts window", e.getCause());
        }
    }

    private static List<List<Card>> emptyHands() {
        List<List<Card>> result = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            result.add(new ArrayList<>());
        }
        return result;
    }

    private static List<List<Card>> copyHands(List<List<Card>> source) {
        List<List<Card>> result = new ArrayList<>();
        for (List<Card> hand : source) {
            result.add(new ArrayList<>(hand));
        }
        return result;
    }

    /** Queen of spades first, then hearts from high to low. */
    private static void sortPenaltyCards(List<Card> pile) {
        pile.sort((a, b) -> {
            if (a.equals(QUEEN_OF_SPADES)) {
                return -1;
            }
            if (b.equals(QUEEN_OF_SPADES)) {
                return 1;
            }
            return b.getRank() - a.getRank();
        });
    }

    // =====================================================================
    // Layout (all in board coordinates)
    // =====================================================================

    /** Top-left corner of card `index` in a hand of `count` cards. */
    private static Point cardPosition(int seat, int index, int count) {
        if (seat == BOTTOM || seat == TOP) {
            int spacing = count <= 1 ? 0 : Math.min(40, (560 - CARD_WIDTH) / (count - 1));
            int width = CARD_WIDTH + (count - 1) * spacing;
            int y = seat == BOTTOM ? BOARD_HEIGHT - CARD_HEIGHT - 14 : 34;
            return new Point(CENTER_X - width / 2 + index * spacing, y);
        }
        int spacing = count <= 1 ? 0 : Math.min(29, (440 - CARD_HEIGHT) / (count - 1));
        int height = CARD_HEIGHT + (count - 1) * spacing;
        int x = seat == LEFT ? 22 : TABLE_WIDTH - 22 - CARD_WIDTH;
        return new Point(x, CENTER_Y - height / 2 + index * spacing);
    }

    /** Which way "toward the middle of the table" is for each seat. */
    private static Point liftDirection(int seat) {
        switch (seat) {
            case BOTTOM:
                return new Point(0, -1);
            case TOP:
                return new Point(0, 1);
            case LEFT:
                return new Point(1, 0);
            default:
                return new Point(-1, 0);
        }
    }

    /** Where each seat's card goes in the trick: a cross in the middle. */
    private static Point trickPosition(int seat) {
        switch (seat) {
            case BOTTOM:
                return new Point(CENTER_X - 30, CENTER_Y + 4);
            case TOP:
                return new Point(CENTER_X - 30, CENTER_Y - 94);
            case LEFT:
                return new Point(CENTER_X - 100, CENTER_Y - 45);
            default:
                return new Point(CENTER_X + 40, CENTER_Y - 45);
        }
    }

    /** The name plate and penalty pile for each seat. */
    private static Rectangle plateBounds(int seat) {
        switch (seat) {
            case BOTTOM:
                return new Rectangle(CENTER_X - 110, 578, 220, 62);
            case TOP:
                return new Rectangle(CENTER_X - 110, 136, 220, 62);
            case LEFT:
                return new Rectangle(106, CENTER_Y - 31, 204, 62);
            default:
                return new Rectangle(TABLE_WIDTH - 106 - 204, CENTER_Y - 31, 204, 62);
        }
    }

    // =====================================================================
    // Drawing
    // =====================================================================

    private class Board extends JPanel {
        private static final long serialVersionUID = 1L;
        private double scale = 1;
        private double offsetX;
        private double offsetY;

        Board() {
            setBackground(PANEL_GREEN);
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    setHovered(cardAt(event.getPoint()));
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    setHovered(-1);
                }

                @Override
                public void mouseClicked(MouseEvent event) {
                    if (pendingChoice != null && SwingUtilities.isLeftMouseButton(event)) {
                        int index = cardAt(event.getPoint());
                        if (index >= 0) {
                            cardClicked(hands.get(choosingSeat).get(index));
                            setHovered(cardAt(event.getPoint()));
                        }
                    }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private void setHovered(int index) {
            if (hovered != index) {
                hovered = index;
                repaint();
            }
        }

        /** The index of the clickable card under the mouse, or -1. */
        private int cardAt(Point screenPoint) {
            if (pendingChoice == null || choosingSeat < 0) {
                return -1;
            }
            double x = (screenPoint.x - offsetX) / scale;
            double y = (screenPoint.y - offsetY) / scale;
            List<Card> hand = hands.get(choosingSeat);
            // Cards are painted in order, so check the frontmost card first.
            for (int i = hand.size() - 1; i >= 0; i--) {
                Rectangle bounds = handCardBounds(choosingSeat, hand, i);
                if (i == hovered) {
                    // Keep the original spot clickable after the card lifts.
                    bounds.add(new Rectangle(cardPosition(choosingSeat, i, hand.size()),
                            new Dimension(CARD_WIDTH, CARD_HEIGHT)));
                }
                if (bounds.contains(x, y)) {
                    return i;
                }
            }
            return -1;
        }

        /** Where card i of a hand is drawn, including any lift. */
        private Rectangle handCardBounds(int seat, List<Card> hand, int i) {
            Point p = cardPosition(seat, i, hand.size());
            Card card = hand.get(i);
            int lift = 0;
            if (lifted.contains(card) || (seat == choosingSeat && selected.contains(card))) {
                lift += LIFT;
            }
            if (seat == choosingSeat && i == hovered) {
                lift += 10;
            }
            Point dir = liftDirection(seat);
            return new Rectangle(p.x + dir.x * lift, p.y + dir.y * lift,
                    CARD_WIDTH, CARD_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            scale = Math.min((double) getWidth() / BOARD_WIDTH,
                    (double) getHeight() / BOARD_HEIGHT);
            offsetX = (getWidth() - BOARD_WIDTH * scale) / 2;
            offsetY = (getHeight() - BOARD_HEIGHT * scale) / 2;
            g.translate(offsetX, offsetY);
            g.scale(scale, scale);

            g.setColor(TABLE_GREEN);
            g.fillRect(0, 0, TABLE_WIDTH, BOARD_HEIGHT);
            drawScoreSheet(g);
            for (int seat = 0; seat < 4; seat++) {
                drawHand(g, seat);
            }
            for (int seat = 0; seat < 4; seat++) {
                drawPlate(g, seat);
            }
            drawTrick(g);
            drawFlyers(g);
            if (callout != null) {
                drawCallout(g, callout);
            }
            if (banner != null) {
                drawBanner(g, banner);
            }
            g.dispose();
        }

        private void drawHand(Graphics2D g, int seat) {
            List<Card> hand = hands.get(seat);
            for (int i = 0; i < hand.size(); i++) {
                Card card = hand.get(i);
                Rectangle r = handCardBounds(seat, hand, i);
                boolean highlight = lifted.contains(card)
                        || (seat == choosingSeat && selected.contains(card));
                drawCard(g, card, r.x, r.y, faceUp[seat], highlight);
            }
        }

        private void drawPlate(Graphics2D g, int seat) {
            Rectangle r = plateBounds(seat);
            boolean isTurn = seat == turnSeat;
            boolean won = winners != null && winners[seat];
            g.setColor(new Color(0, 40, 25, 190));
            g.fillRoundRect(r.x, r.y, r.width, r.height, 12, 12);
            g.setColor(SEAT_COLORS[seat]);
            g.fillRoundRect(r.x, r.y, 6, r.height, 6, 6);
            if (isTurn || won) {
                g.setColor(GOLD);
                g.setStroke(new BasicStroke(3));
                g.drawRoundRect(r.x, r.y, r.width, r.height, 12, 12);
                g.setStroke(new BasicStroke(1));
            }

            // Points this round, on the right.
            String points = Integer.toString(roundPoints[seat]);
            g.setFont(new Font(FONT, Font.BOLD, 20));
            FontMetrics fm = g.getFontMetrics();
            int pointsX = r.x + r.width - 10 - fm.stringWidth(points);
            g.setColor(roundPoints[seat] > 0 ? new Color(255, 120, 120) : DIM_WHITE);
            g.drawString(points, pointsX, r.y + 23);

            // Name on the left, shrunk to fit.
            int nameWidth = pointsX - (r.x + 14) - 8;
            if (moonWatch == seat) {
                nameWidth -= 20;
            }
            Font nameFont = fitFont(g, names[seat], Font.BOLD, 15, 10, nameWidth);
            g.setFont(nameFont);
            g.setColor(SEAT_COLORS[seat]);
            g.drawString(names[seat], r.x + 14, r.y + 21);
            if (moonWatch == seat) {
                int moonX = r.x + 14 + g.getFontMetrics().stringWidth(names[seat]) + 12;
                drawMoon(g, moonX, r.y + 15, 8, GOLD);
            }

            // Penalty cards taken this round.
            List<Card> pile = taken.get(seat);
            int n = pile.size();
            int step = n <= 1 ? 0 : Math.min(13, (r.width - 24 - MINI_WIDTH) / (n - 1));
            for (int i = 0; i < n; i++) {
                drawMini(g, pile.get(i), r.x + 14 + i * step, r.y + 27);
            }
        }

        private void drawTrick(Graphics2D g) {
            if (turnSeat >= 0 && trick[turnSeat] == null && flyers.isEmpty()
                    && lifted.isEmpty()) {
                Point p = trickPosition(turnSeat);
                g.setColor(new Color(255, 255, 255, 70));
                g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND, 1, new float[]{6, 6}, 0));
                g.drawRoundRect(p.x, p.y, CARD_WIDTH, CARD_HEIGHT, 9, 9);
                g.setStroke(new BasicStroke(1));
            }
            for (int seat = 0; seat < 4; seat++) {
                if (trick[seat] != null) {
                    Point p = trickPosition(seat);
                    drawCard(g, trick[seat], p.x, p.y, true, false);
                    if (seat == winnerSeat) {
                        g.setColor(GOLD);
                        g.setStroke(new BasicStroke(4));
                        g.drawRoundRect(p.x - 3, p.y - 3, CARD_WIDTH + 6, CARD_HEIGHT + 6,
                                12, 12);
                        g.setStroke(new BasicStroke(1));
                    }
                }
            }
        }

        private void drawFlyers(Graphics2D g) {
            double t = ease(flyProgress);
            for (Flyer f : flyers) {
                double x = f.fromX + (f.toX - f.fromX) * t;
                double y = f.fromY + (f.toY - f.fromY) * t;
                if (f.shrink) {
                    double s = 1 - 0.6 * t;
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.translate(x + CARD_WIDTH / 2.0, y + CARD_HEIGHT / 2.0);
                    g2.scale(s, s);
                    drawCard(g2, f.card, -CARD_WIDTH / 2, -CARD_HEIGHT / 2, true, false);
                    g2.dispose();
                } else {
                    drawCard(g, f.card, (int) x, (int) y, f.isFaceUp, false);
                }
            }
        }

        private double ease(double t) {
            return t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
        }

        private void drawCallout(Graphics2D g, String text) {
            g.setFont(fitFont(g, text, Font.BOLD, 20, 12, TABLE_WIDTH - 260));
            FontMetrics fm = g.getFontMetrics();
            int w = fm.stringWidth(text) + 36;
            int h = 40;
            int x = CENTER_X - w / 2;
            int y = 526;
            g.setColor(new Color(0, 0, 0, 200));
            g.fillRoundRect(x, y, w, h, 20, 20);
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(2));
            g.drawRoundRect(x, y, w, h, 20, 20);
            g.setStroke(new BasicStroke(1));
            g.drawString(text, x + 18, y + 27);
        }

        private void drawBanner(Graphics2D g, Banner b) {
            int w = 540;
            int lineHeight = 30;
            int h = 84 + b.lines.size() * lineHeight;
            int x = CENTER_X - w / 2;
            int y = CENTER_Y - h / 2;
            g.setColor(new Color(0, 25, 15, 225));
            g.fillRoundRect(x, y, w, h, 24, 24);
            g.setColor(b.titleColor);
            g.setStroke(new BasicStroke(2));
            g.drawRoundRect(x, y, w, h, 24, 24);
            g.setStroke(new BasicStroke(1));
            g.setFont(fitFont(g, b.title, Font.BOLD, 32, 16, w - 40));
            centerText(g, b.title, CENTER_X, y + 50);
            g.setColor(SOFT_WHITE);
            for (int i = 0; i < b.lines.size(); i++) {
                String line = b.lines.get(i);
                g.setFont(fitFont(g, line, Font.PLAIN, 20, 12, w - 40));
                centerText(g, line, CENTER_X, y + 92 + i * lineHeight);
            }
        }

        // ---- Score sheet ----

        private void drawScoreSheet(Graphics2D g) {
            int left = TABLE_WIDTH + 10;
            int labelWidth = 56;
            int colWidth = 72;
            int colX = left + labelWidth;

            g.setColor(SOFT_WHITE);
            g.setFont(new Font(FONT, Font.BOLD, 24));
            String title = roundNumber < 0 ? "Hearts" : "Round " + (roundNumber + 1);
            g.drawString(title, left, 38);
            if (gameTitle != null) {
                g.setColor(GOLD);
                g.setFont(new Font(FONT, Font.BOLD, 16));
                FontMetrics gm = g.getFontMetrics();
                g.drawString(gameTitle, BOARD_WIDTH - 14 - gm.stringWidth(gameTitle), 36);
            }
            g.setFont(new Font(FONT, Font.PLAIN, 14));
            g.setColor(DIM_WHITE);
            g.drawString(passText, left, 58);

            // Column headers: names, split onto two lines if needed.
            for (int seat = 0; seat < 4; seat++) {
                int cx = colX + seat * colWidth + colWidth / 2;
                g.setColor(SEAT_COLORS[seat]);
                g.fillRect(cx - colWidth / 2 + 4, 72, colWidth - 8, 3);
                String[] lines = splitName(names[seat]);
                for (int i = 0; i < lines.length; i++) {
                    g.setFont(fitFont(g, lines[i], Font.BOLD, 13, 9, colWidth - 6));
                    centerText(g, lines[i], cx, 92 + i * 15);
                }
            }

            // One row per finished round, plus the round in progress.
            int rowHeight = 25;
            int top = 136;
            int maxRows = 13;
            boolean inProgress = roundNumber >= 0 && history.size() <= roundNumber;
            int rowsWanted = history.size() + (inProgress ? 1 : 0);
            int first = Math.max(0, rowsWanted - maxRows);
            int y = top;
            if (first > 0) {
                g.setColor(DIM_WHITE);
                g.setFont(new Font(FONT, Font.PLAIN, 13));
                g.drawString("… " + first + " earlier", left, y - 6);
            }
            for (int r = first; r < history.size(); r++) {
                drawHistoryRow(g, r, left, colX, colWidth, y);
                y += rowHeight;
            }
            if (inProgress) {
                g.setColor(new Color(255, 255, 255, 25));
                g.fillRoundRect(left - 4, y - 18, BOARD_WIDTH - left - 6, 24, 8, 8);
                g.setColor(GOLD);
                g.setFont(new Font(FONT, Font.ITALIC, 14));
                g.drawString("now", left, y);
                g.setFont(new Font(FONT, Font.BOLD | Font.ITALIC, 16));
                for (int seat = 0; seat < 4; seat++) {
                    int cx = colX + seat * colWidth + colWidth / 2;
                    centerText(g, Integer.toString(roundPoints[seat]), cx, y);
                }
                y += rowHeight;
            }

            // Totals: during a round, the total includes the round so far.
            int totalsY = top + maxRows * rowHeight + 12;
            g.setColor(DIM_WHITE);
            g.drawLine(left, totalsY - 22, BOARD_WIDTH - 14, totalsY - 22);
            g.setColor(SOFT_WHITE);
            g.setFont(new Font(FONT, Font.BOLD, 15));
            g.drawString("Total", left, totalsY);
            int[] shown = new int[4];
            int lowest = Integer.MAX_VALUE;
            for (int seat = 0; seat < 4; seat++) {
                shown[seat] = totals[seat] + (inProgress ? roundPoints[seat] : 0);
                lowest = Math.min(lowest, shown[seat]);
            }
            for (int seat = 0; seat < 4; seat++) {
                int cx = colX + seat * colWidth + colWidth / 2;
                if (shown[seat] == lowest && roundNumber >= 0) {
                    g.setColor(new Color(255, 190, 47, 70));
                    g.fillRoundRect(cx - 30, totalsY - 22, 60, 30, 10, 10);
                }
                g.setColor(Color.WHITE);
                g.setFont(new Font(FONT, Font.BOLD, 22));
                centerText(g, Integer.toString(shown[seat]), cx, totalsY);

                // Progress toward 100.
                int barX = cx - 30;
                int barY = totalsY + 14;
                g.setColor(new Color(255, 255, 255, 40));
                g.fillRect(barX, barY, 60, 8);
                g.setColor(SEAT_COLORS[seat]);
                g.fillRect(barX, barY, (int) (60 * Math.min(100, shown[seat]) / 100.0), 8);
            }
            g.setFont(new Font(FONT, Font.PLAIN, 11));
            g.setColor(DIM_WHITE);
            g.drawString("to 100", left, totalsY + 22);

            // Game wins so far in a series.
            int logY = totalsY + 62;
            if (seriesWins != null) {
                int winsY = totalsY + 56;
                g.setColor(SOFT_WHITE);
                g.setFont(new Font(FONT, Font.BOLD, 15));
                g.drawString("Wins", left, winsY);
                for (int seat = 0; seat < 4; seat++) {
                    int cx = colX + seat * colWidth + colWidth / 2;
                    g.setColor(seriesWins[seat] > 0 ? GOLD : DIM_WHITE);
                    g.setFont(new Font(FONT, Font.BOLD, 20));
                    centerText(g, formatWins(seriesWins[seat]), cx, winsY);
                }
                logY = winsY + 40;
            }

            // Highlights of the match so far.
            g.setColor(SOFT_WHITE);
            g.setFont(new Font(FONT, Font.BOLD, 15));
            g.drawString("Highlights", left, logY);
            g.setFont(new Font(FONT, Font.PLAIN, 13));
            int maxLines = (BOARD_HEIGHT - logY - 10) / 18;
            int start = Math.max(0, highlights.size() - maxLines);
            for (int i = start; i < highlights.size(); i++) {
                String line = highlights.get(i);
                g.setColor(line.contains("moon!") ? GOLD : DIM_WHITE);
                g.setFont(fitFont(g, line, Font.PLAIN, 13, 9, BOARD_WIDTH - left - 10));
                g.drawString(line, left, logY + 20 + (i - start) * 18);
            }
        }

        private void drawHistoryRow(Graphics2D g, int r, int left, int colX, int colWidth,
                int y) {
            int shooter = moonShooters.get(r);
            g.setColor(DIM_WHITE);
            g.setFont(new Font(FONT, Font.PLAIN, 14));
            g.drawString("R" + (r + 1), left, y);
            for (int seat = 0; seat < 4; seat++) {
                int cx = colX + seat * colWidth + colWidth / 2;
                int points = history.get(r)[seat];
                if (seat == shooter) {
                    drawMoon(g, cx - 14, y - 5, 7, GOLD);
                    g.setColor(GOLD);
                    g.setFont(new Font(FONT, Font.BOLD, 15));
                    centerText(g, "0", cx + 6, y);
                } else {
                    g.setColor(points == 0 ? DIM_WHITE : SOFT_WHITE);
                    g.setFont(new Font(FONT, points >= 13 ? Font.BOLD : Font.PLAIN, 15));
                    centerText(g, Integer.toString(points), cx, y);
                }
            }
        }
    }

    // =====================================================================
    // Card drawing
    // =====================================================================

    private static void drawCard(Graphics2D g, Card card, int x, int y, boolean isFaceUp,
            boolean highlight) {
        g.setColor(Color.WHITE);
        g.fillRoundRect(x, y, CARD_WIDTH, CARD_HEIGHT, 9, 9);
        if (isFaceUp && card != null) {
            drawFace(g, card, x, y);
        } else {
            drawBack(g, x, y);
        }
        if (highlight) {
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(3));
            g.drawRoundRect(x + 1, y + 1, CARD_WIDTH - 3, CARD_HEIGHT - 3, 9, 9);
            g.setStroke(new BasicStroke(1));
        } else {
            g.setColor(Color.GRAY);
            g.drawRoundRect(x, y, CARD_WIDTH - 1, CARD_HEIGHT - 1, 9, 9);
        }
    }

    /**
     * The rank and a small suit sit side by side in the top-left corner, so
     * they stay visible whether cards overlap sideways or downward.
     */
    private static void drawFace(Graphics2D g, Card card, int x, int y) {
        Suit suit = card.getSuit();
        g.setColor(isRed(suit) ? CARD_RED : Color.BLACK);
        String name = card.toString();
        String rank = name.substring(0, name.length() - 1);
        g.setFont(new Font(FONT, Font.BOLD, 16));
        g.drawString(rank, x + 4, y + 19);
        int rankWidth = g.getFontMetrics().stringWidth(rank);
        drawSuit(g, suit, x + 4 + rankWidth + 8, y + 12, 6);
        drawSuit(g, suit, x + CARD_WIDTH / 2, y + 58, 14);
    }

    private static void drawMini(Graphics2D g, Card card, int x, int y) {
        g.setColor(Color.WHITE);
        g.fillRoundRect(x, y, MINI_WIDTH, MINI_HEIGHT, 5, 5);
        g.setColor(Color.GRAY);
        g.drawRoundRect(x, y, MINI_WIDTH - 1, MINI_HEIGHT - 1, 5, 5);
        Suit suit = card.getSuit();
        g.setColor(isRed(suit) ? CARD_RED : Color.BLACK);
        String name = card.toString();
        g.setFont(new Font(FONT, Font.BOLD, 10));
        g.drawString(name.substring(0, name.length() - 1), x + 2, y + 11);
        drawSuit(g, suit, x + MINI_WIDTH / 2 + 2, y + 22, 5);
    }

    private static void drawBack(Graphics2D g, int x, int y) {
        g.setColor(new Color(160, 35, 50));
        g.fillRoundRect(x + 3, y + 3, CARD_WIDTH - 6, CARD_HEIGHT - 6, 7, 7);
        g.setColor(new Color(230, 137, 146));
        for (int lineX = x + 8; lineX < x + CARD_WIDTH - 5; lineX += 6) {
            g.drawLine(lineX, y + 6, lineX, y + CARD_HEIGHT - 7);
        }
        for (int lineY = y + 8; lineY < y + CARD_HEIGHT - 5; lineY += 6) {
            g.drawLine(x + 6, lineY, x + CARD_WIDTH - 7, lineY);
        }
    }

    private static boolean isRed(Suit suit) {
        return suit == Suit.HEARTS || suit == Suit.DIAMONDS;
    }

    private static void drawSuit(Graphics2D g, Suit suit, int x, int y, int size) {
        int radius = size / 2;
        int offset = size / 4;
        int stem = Math.max(2, size / 4);
        switch (suit) {
            case CLUBS:
                fillCircle(g, x, y - radius, radius);
                fillCircle(g, x - radius, y + offset, radius);
                fillCircle(g, x + radius, y + offset, radius);
                g.fillRect(x - stem / 2, y, stem, size);
                break;
            case DIAMONDS:
                g.fillPolygon(new int[]{x, x + size, x, x - size},
                        new int[]{y - size, y, y + size, y}, 4);
                break;
            case SPADES:
                g.fillPolygon(new int[]{x - size, x, x + size},
                        new int[]{y + offset, y - size, y + offset}, 3);
                fillCircle(g, x - radius, y + offset, radius);
                fillCircle(g, x + radius, y + offset, radius);
                g.fillRect(x - stem / 2, y + offset, stem, size);
                break;
            case HEARTS:
                fillCircle(g, x - radius, y - offset, radius);
                fillCircle(g, x + radius, y - offset, radius);
                g.fillPolygon(new int[]{x - size, x, x + size},
                        new int[]{y - offset, y + size, y - offset}, 3);
                break;
        }
    }

    private static void fillCircle(Graphics2D g, int x, int y, int radius) {
        g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
    }

    /** A crescent moon centered at (x, y). */
    private static void drawMoon(Graphics2D g, int x, int y, int radius, Color color) {
        Area moon = new Area(new Ellipse2D.Double(x - radius, y - radius,
                2 * radius, 2 * radius));
        moon.subtract(new Area(new Ellipse2D.Double(x - radius + radius * 0.7,
                y - radius - radius * 0.3, 2 * radius, 2 * radius)));
        g.setColor(color);
        g.fill(moon);
    }

    // =====================================================================
    // Text helpers
    // =====================================================================

    private static Font fitFont(Graphics2D g, String text, int style, int size,
            int minSize, int maxWidth) {
        Font font = new Font(FONT, style, size);
        while (size > minSize && g.getFontMetrics(font).stringWidth(text) > maxWidth) {
            size--;
            font = new Font(FONT, style, size);
        }
        return font;
    }

    private static void centerText(Graphics2D g, String text, int centerX, int baseline) {
        g.drawString(text, centerX - g.getFontMetrics().stringWidth(text) / 2, baseline);
    }

    /** Shows a shared win as a fraction, e.g. 1.5 as "1½". */
    static String formatWins(double wins) {
        int whole = (int) Math.floor(wins + 1e-9);
        double part = wins - whole;
        String fraction = Math.abs(part - 0.5) < 1e-6 ? "½"
                : Math.abs(part - 1.0 / 3) < 1e-6 ? "⅓"
                : Math.abs(part - 0.25) < 1e-6 ? "¼"
                : part > 1e-6 ? String.format(Locale.US, "%.2f", part).substring(1) : "";
        if (whole == 0 && !fraction.isEmpty()) {
            return fraction;
        }
        return whole + fraction;
    }

    /**
     * A short form of a name for the score sheet's narrow columns: drops a
     * trailing "Player" and splits CamelCase into at most two balanced lines.
     */
    private static String[] splitName(String name) {
        String shorter = name.replaceFirst("[Pp]layer(\\d*)$", "$1");
        if (!shorter.isEmpty()) {
            name = shorter;
        }
        if (name.length() <= 9) {
            return new String[]{name};
        }
        List<Integer> breaks = new ArrayList<>();
        for (int i = 1; i < name.length(); i++) {
            if (Character.isUpperCase(name.charAt(i)) || name.charAt(i) == ' '
                    || (Character.isDigit(name.charAt(i))
                        && !Character.isDigit(name.charAt(i - 1)))) {
                breaks.add(i);
            }
        }
        if (breaks.isEmpty()) {
            return new String[]{name};
        }
        int best = breaks.get(0);
        for (int b : breaks) {
            if (Math.abs(name.length() - 2 * b) < Math.abs(name.length() - 2 * best)) {
                best = b;
            }
        }
        return new String[]{name.substring(0, best).trim(), name.substring(best).trim()};
    }

    /** Draws a sample position, to check the layout without playing a game. */
    public static void main(String[] args) {
        Deck deck = new Deck();
        List<List<Card>> sample = new ArrayList<>();
        for (int player = 0; player < 4; player++) {
            List<Card> hand = new ArrayList<>();
            for (int i = 0; i < 13; i++) {
                hand.add(deck.draw());
            }
            Collections.sort(hand);
            sample.add(hand);
        }
        GUI gui = new GUI();
        gui.setPlayerNames(new String[]{"Bottom", "LeftPlayer", "NotSoIntelligentPlayer",
            "Right"});
        gui.setPace(new Pace(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        gui.startRound(0, 1, sample, new int[4]);
    }
}
