package hearts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a game of Hearts. Players are numbered 0 to 3, in the order they play.
 * In the GUI, 0 is at the bottom, 1 on the left, 2 at the top, and 3 on the
 * right.
 *
 * <p>Computer players get {@link #TIME_LIMIT_MS} milliseconds for each pass
 * or play. A player that takes longer, makes an illegal move, or throws an
 * exception gets SimplePlayer's move instead. Illegal moves and exceptions
 * also disqualify the player; running out of time does not.
 */
public class Engine {
    /** How long a computer player may take to choose a pass or a play. */
    public static final long TIME_LIMIT_MS = 100;

    /** Pass directions by round: left, right, across, then no pass. */
    private static final int[] PASS_OFFSETS = {1, 3, 2, 0};

    /** If a timed-out call still hasn't finished after this long, give up on it. */
    private static final long STUCK_LIMIT_MS = 5000;

    private final Player[] players;
    private final List<List<Card>> hands;
    private final int[] scores;
    private final boolean[] disqualified;
    private final GUI gui; // null when playing without a window
    private final Random random;
    private boolean verbose = true;
    private int targetScore = 100;

    // Statistics, for tournaments.
    private final int[] timeouts = new int[4];
    private final int[] moons = new int[4];
    private final long[] slowestNanos = new long[4];
    private int roundsPlayed;
    private boolean[] winners;

    // Each computer player runs on its own thread, so the engine can stop
    // waiting when time runs out. A call that ran out of time keeps going in
    // the background; we wait for it to finish before asking that player
    // anything else, so a player never runs two calls at once.
    private final ExecutorService[] threads = new ExecutorService[4];
    private final Future<?>[] lateCalls = new Future<?>[4];
    private final boolean[] stuck = new boolean[4];
    private boolean lastCallTimedOut;
    private Throwable lastCallError;

    /**
     * Creates a game in a new window. If there's a human player, only the
     * human's hand is shown; otherwise all four hands are.
     */
    public Engine(Player[] players) {
        this(players, new GUI(), new Random());
        boolean anyHuman = false;
        for (Player p : players) {
            if (p.isHuman()) {
                anyHuman = true;
            }
        }
        for (int i = 0; i < 4; i++) {
            gui.setHandFaceUp(i, !anyHuman || players[i].isHuman());
        }
    }

    /**
     * Creates a game shown in the given GUI, which may be null to play
     * without a window. The random number generator decides the deals.
     */
    public Engine(Player[] players, GUI gui, Random random) {
        if (players.length != 4) {
            throw new IllegalArgumentException("Hearts needs exactly 4 players");
        }
        this.players = players.clone();
        this.gui = gui;
        this.random = random;
        hands = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            hands.add(new ArrayList<>());
        }
        scores = new int[4];
        disqualified = new boolean[4];

        if (gui != null) {
            String[] names = new String[4];
            for (int i = 0; i < 4; i++) {
                names[i] = players[i].isHuman() ? "Human"
                        : players[i].getClass().getSimpleName();
                if (players[i] instanceof HumanPlayer) {
                    ((HumanPlayer) players[i]).useGUI(gui, i);
                }
            }
            gui.setPlayerNames(names);
        }
    }

    /** The game ends after the round in which someone reaches this score. */
    public void setTargetScore(int targetScore) {
        this.targetScore = targetScore;
    }

    /** Turns printing of game events on or off. */
    public void setVerbose(boolean verbose) {
        this.verbose = verbose;
    }

    private void log(String message) {
        if (verbose) {
            System.out.println(message);
        }
    }

    /**
     * Plays rounds until a player reaches the target score (100 unless
     * changed), and returns the final scores.
     */
    public int[] playGame() {
        try {
            int round = 0;
            while (!gameOver()) {
                deal();
                int offset = PASS_OFFSETS[round % 4];
                if (gui != null) {
                    gui.startRound(round, offset, hands, scores);
                }
                if (offset != 0) {
                    passCards(offset);
                }
                playRound(round);
                printScores();
                round++;
            }
            roundsPlayed = round;
        } finally {
            for (ExecutorService thread : threads) {
                if (thread != null) {
                    thread.shutdown();
                }
            }
        }

        // The lowest score wins, among players who weren't disqualified.
        int lowest = -1;
        for (int i = 0; i < 4; i++) {
            if (!disqualified[i] && (lowest == -1 || scores[i] < lowest)) {
                lowest = scores[i];
            }
        }
        winners = new boolean[4];
        if (lowest == -1) {
            log("Every player was disqualified, so no one wins.");
        }
        for (int i = 0; i < 4; i++) {
            if (!disqualified[i] && scores[i] == lowest) {
                winners[i] = true;
                log("Player " + i + " wins!");
            }
        }
        if (gui != null) {
            gui.gameOver(scores, winners);
        }
        return scores.clone();
    }

    // ---- Results, for tournaments ----

    public int[] getScores() {
        return scores.clone();
    }

    /** Which players won; ties are possible. Call after playGame(). */
    public boolean[] getWinners() {
        return winners.clone();
    }

    public boolean isDisqualified(int player) {
        return disqualified[player];
    }

    /** How many moves this player ran out of time on. */
    public int getTimeouts(int player) {
        return timeouts[player];
    }

    /** How many times this player shot the moon. */
    public int getMoons(int player) {
        return moons[player];
    }

    /** The longest this player took to answer, in milliseconds. */
    public double getSlowestMillis(int player) {
        return slowestNanos[player] / 1e6;
    }

    public int getRoundsPlayed() {
        return roundsPlayed;
    }

    /**
     * Logs an illegal move by player p, and disqualifies p if p is a computer
     * player. The engine then makes a legal move for p, so the game can go on.
     */
    private void illegalMove(int p, String message) {
        if (lastCallError != null) {
            message = "threw " + lastCallError;
        }
        log("Player " + p + " " + message + "; playing for them.");
        if (!players[p].isHuman() && !disqualified[p]) {
            disqualified[p] = true;
            log("Player " + p + " is disqualified.");
        }
    }

    private void tooSlow(int p) {
        log("Player " + p + " took longer than " + TIME_LIMIT_MS
                + " ms; playing for them.");
    }

    private boolean gameOver() {
        for (int i = 0; i < 4; i++) {
            if (scores[i] >= targetScore) {
                return true;
            }
        }
        return false;
    }

    private void printScores() {
        log("Scores:");
        for (int i = 0; i < 4; i++) {
            String note = "";
            if (disqualified[i]) {
                note = " (disqualified)";
            }
            log("  Player " + i + ": " + scores[i] + note);
        }
    }

    /**
     * Asks player p for a move by running call, and returns the answer.
     * Returns null if the player is a computer and took longer than
     * TIME_LIMIT_MS (lastCallTimedOut is then true), or if the call threw an
     * exception (lastCallError is then set).
     */
    private <T> T ask(int p, Callable<T> call) {
        lastCallTimedOut = false;
        lastCallError = null;

        if (players[p].isHuman()) {
            try {
                return call.call();
            } catch (Exception e) {
                lastCallError = e;
                return null;
            }
        }

        if (stuck[p]) {
            lastCallTimedOut = true;
            timeouts[p]++;
            return null;
        }
        if (lateCalls[p] != null) {
            try {
                lateCalls[p].get(STUCK_LIMIT_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                log("Player " + p + " is stuck; playing all of its moves from now on.");
                stuck[p] = true;
                lastCallTimedOut = true;
                timeouts[p]++;
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (ExecutionException e) {
                // That answer was already replaced; nothing more to do.
            }
            lateCalls[p] = null;
        }

        if (threads[p] == null) {
            int seat = p;
            threads[p] = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "hearts-player-" + seat);
                thread.setDaemon(true);
                return thread;
            });
        }
        long start = System.nanoTime();
        Future<T> future = threads[p].submit(call);
        try {
            T answer = future.get(TIME_LIMIT_MS, TimeUnit.MILLISECONDS);
            slowestNanos[p] = Math.max(slowestNanos[p], System.nanoTime() - start);
            return answer;
        } catch (TimeoutException e) {
            slowestNanos[p] = Math.max(slowestNanos[p], System.nanoTime() - start);
            lateCalls[p] = future;
            lastCallTimedOut = true;
            timeouts[p]++;
            return null;
        } catch (ExecutionException e) {
            lastCallError = e.getCause();
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Shuffles and deals 13 cards to each player.
     */
    private void deal() {
        Deck deck = new Deck(random);
        for (int i = 0; i < 4; i++) {
            hands.get(i).clear();
        }
        for (int i = 0; i < 13; i++) {
            for (int p = 0; p < 4; p++) {
                hands.get(p).add(deck.draw());
            }
        }
        for (int p = 0; p < 4; p++) {
            Collections.sort(hands.get(p));
        }
    }

    /**
     * Each player passes three cards to the player offset seats after them:
     * 1 is left, 2 is across, and 3 is right.
     */
    private void passCards(int offset) {
        // Every player chooses before any cards change hands.
        Card[][] passed = new Card[4][3];
        for (int p = 0; p < 4; p++) {
            final int player = p;
            List<Card> hand = hands.get(p);
            List<Card> copy = new ArrayList<>(hand);
            GameState state = new GameState(new ArrayList<>(), 0);
            Card[] cards = ask(p, () -> players[player].pass(state, copy));
            if (lastCallTimedOut) {
                tooSlow(p);
                cards = new SimplePlayer().pass(state, new ArrayList<>(hand));
            } else if (!passValid(hand, cards)) {
                illegalMove(p, "made an illegal pass");
                cards = new SimplePlayer().pass(state, new ArrayList<>(hand));
            }
            passed[p] = cards;
        }

        for (int p = 0; p < 4; p++) {
            for (Card c : passed[p]) {
                hands.get(p).remove(c);
                hands.get((p + offset) % 4).add(c);
            }
        }
        for (int p = 0; p < 4; p++) {
            Collections.sort(hands.get(p));
        }
        if (gui != null) {
            gui.showPass(passed, offset, hands);
        }
    }

    /**
     * Says whether cards is three different cards from hand.
     */
    private boolean passValid(List<Card> hand, Card[] cards) {
        if (cards == null || cards.length != 3) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            if (cards[i] == null || !hand.contains(cards[i])) {
                return false;
            }
            for (int j = 0; j < i; j++) {
                if (cards[i].equals(cards[j])) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Plays the 13 tricks of a round, and adds the points to the scores.
     */
    private void playRound(int round) {
        int leader = 0;
        for (int p = 0; p < 4; p++) {
            if (hands.get(p).contains(new Card(2, Suit.CLUBS))) {
                leader = p;
            }
        }

        int[] roundPoints = new int[4];
        List<List<Card>> previousTricks = new ArrayList<>();
        for (int t = 0; t < 13; t++) {
            List<Card> trick = playTrick(leader, previousTricks);
            previousTricks.add(trick);
            int winner = (leader + Rules.trickWinner(trick)) % 4;
            roundPoints[winner] += Rules.trickPoint(trick);
            if (gui != null) {
                gui.trickWon(trick, winner, roundPoints);
            }
            leader = winner;
        }

        int[] finalPoints = roundPoints.clone();
        int shooter = applyMoonRule(finalPoints);
        if (shooter >= 0) {
            log("Player " + shooter + " shot the moon!");
            moons[shooter]++;
        }
        for (int p = 0; p < 4; p++) {
            scores[p] += finalPoints[p];
        }
        if (gui != null) {
            gui.roundOver(roundPoints, finalPoints, shooter, scores);
        }
    }

    /**
     * Shooting the moon: if one player took all 26 points, they get 0 and
     * everyone else gets 26. Returns the shooter, or -1 if no one shot the
     * moon.
     */
    private static int applyMoonRule(int[] points) {
        for (int p = 0; p < 4; p++) {
            if (points[p] == 26) {
                for (int i = 0; i < 4; i++) {
                    points[i] = 26;
                }
                points[p] = 0;
                // Stop here: the other players now have 26 too, and must not
                // be mistaken for shooters.
                return p;
            }
        }
        return -1;
    }

    /**
     * Plays one trick, starting with the given leader, and returns the cards
     * played, in the order they were played. previousTricks holds the tricks
     * already played in this round.
     */
    private List<Card> playTrick(int leader, List<List<Card>> previousTricks) {
        List<Card> trick = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int p = (leader + i) % 4;
            List<Card> hand = hands.get(p);
            List<Card> copy = new ArrayList<>(hand);
            GameState state = new GameState(trick, leader, previousTricks);
            if (gui != null) {
                gui.showTurn(p);
            }
            Card card = ask(p, () -> players[p].play(state, copy));
            if (lastCallTimedOut) {
                tooSlow(p);
                card = new SimplePlayer().play(state, new ArrayList<>(hand));
            } else if (card == null || !hand.contains(card)
                    || !Rules.playValid(state, hand, card)) {
                illegalMove(p, "made an illegal play (" + card + ")");
                card = new SimplePlayer().play(state, new ArrayList<>(hand));
            }
            hand.remove(card);
            trick.add(card);
            if (gui != null) {
                gui.cardPlayed(p, card, trick);
            }
        }
        return trick;
    }

    public static void main(String[] args) {
        Player[] players = new Player[4];
        players[0] = new HumanPlayer();
        players[1] = new SimplePlayer();
        players[2] = new SimplePlayer();
        players[3] = new SimplePlayer();

        Engine engine = new Engine(players);
        engine.playGame();
    }
}
