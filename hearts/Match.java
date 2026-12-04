package hearts;

import hearts.players.HeartsBreaker;
import hearts.players.McGuirePlayer;
import hearts.players.Nyanyona;
import hearts.players.QueenDodgerPlayer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Supplier;

/**
 * Runs and animates Hearts matches (games to 100) in a window where
 * everyone's cards are visible. Players can be any mix of computer players
 * and HumanPlayers; humans choose cards by clicking.
 */
public class Match {
    /** How long the result of one game of a series stays up before the next. */
    private static final int BETWEEN_GAMES_MS = 8000;

    /**
     * Plays the first round slowly enough to follow every card, then speeds
     * through to the end of the match. Returns the final scores.
     */
    public static int[] watch(Player[] players) {
        return play(players, 1);
    }

    /** Plays the whole match at watching speed (two cards a second). */
    public static int[] watchEveryRound(Player[] players) {
        return play(players, Integer.MAX_VALUE);
    }

    /**
     * Plays the first slowRounds rounds at Pace.WATCH and the rest at
     * Pace.FAST. Returns the final scores.
     */
    public static int[] play(Player[] players, int slowRounds) {
        GUI gui = new GUI();
        gui.setPace(Pace.WATCH, slowRounds, Pace.FAST);
        Engine engine = new Engine(players, gui, new Random());
        return engine.playGame();
    }

    /**
     * Plays a series of games to 100 at the given pace, with the players in
     * the given seats for every game. Each game starts from brand-new player
     * objects, so every game is exactly a normal game of Hearts to them.
     *
     * <p>Each game's winner gets a win (players tied for the lowest score
     * split it). Most wins takes the series; if that's tied, the lowest
     * total points across all games breaks the tie.
     *
     * @return each seat's game wins
     */
    public static double[] playSeries(List<Supplier<Player>> seats, int games, Pace pace) {
        return playSeries(seats, games, pace, 0, pace, new GUI());
    }

    /**
     * Plays a series where the first slowRounds rounds of the first game are
     * at Pace.WATCH, and everything after that (including later games) is
     * at Pace.FAST.
     */
    public static double[] playSeries(List<Supplier<Player>> seats, int games,
            int slowRounds) {
        return playSeries(seats, games, Pace.WATCH, slowRounds, Pace.FAST, new GUI());
    }

    static double[] playSeries(List<Supplier<Player>> seats, int games, Pace firstPace,
            int firstRounds, Pace laterPace, GUI gui) {
        double[] wins = new double[4];
        int[] totalPoints = new int[4];
        String[] names = new String[4];

        for (int game = 0; game < games; game++) {
            Player[] players = new Player[4];
            for (int i = 0; i < 4; i++) {
                players[i] = seats.get(i).get();
                names[i] = players[i].isHuman() ? "Human"
                        : players[i].getClass().getSimpleName();
            }
            Engine engine = new Engine(players, gui, new Random());
            if (game == 0) {
                gui.setPace(firstPace, firstRounds, laterPace);
            } else {
                gui.setPace(laterPace);
            }
            gui.setPlayerNames(names);
            gui.startGame(game, games, wins);
            int[] scores = engine.playGame();
            boolean[] winners = engine.getWinners();

            int winnerCount = 0;
            for (boolean w : winners) {
                winnerCount += w ? 1 : 0;
            }
            for (int i = 0; i < 4; i++) {
                totalPoints[i] += scores[i];
                if (winners[i]) {
                    wins[i] += 1.0 / winnerCount;
                }
            }
            gui.showSeriesWins(wins);
            System.out.printf("Game %d: %s%n", game + 1, describe(names, scores));
            if (game < games - 1) {
                gui.pause(BETWEEN_GAMES_MS);
            }
        }

        // Most wins, then fewest total points.
        Integer[] order = {0, 1, 2, 3};
        java.util.Arrays.sort(order, (a, b) -> wins[a] != wins[b]
                ? Double.compare(wins[b], wins[a]) : totalPoints[a] - totalPoints[b]);
        List<String> lines = new ArrayList<>();
        for (int seat : order) {
            lines.add(String.format(Locale.US, "%s:  %s %s,  %d points", names[seat],
                    GUI.formatWins(wins[seat]), wins[seat] == 1 ? "win" : "wins",
                    totalPoints[seat]));
        }
        gui.seriesOver(names[order[0]] + " wins the series!", lines);
        System.out.println("Series: " + String.join("; ", lines));
        return wins;
    }

    private static String describe(String[] names, int[] scores) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            parts.add(names[i] + " " + scores[i]);
        }
        return String.join(", ", parts);
    }

    /** The tournament's top four, placed in random seats. */
    static List<Supplier<Player>> finalists() {
        List<Supplier<Player>> finalists = new ArrayList<>(List.of(
                QueenDodgerPlayer::new,
                Nyanyona::new,
                McGuirePlayer::new,
                HeartsBreaker::new));
        Collections.shuffle(finalists);
        return finalists;
    }

    /** The in-class final. Seats: 0 bottom, 1 left, 2 top, 3 right. */
    public static void main(String[] args) {
        // A 3-game series: the very first round at watching speed, then fast.
        playSeries(finalists(), 3, 1);
    }
}
