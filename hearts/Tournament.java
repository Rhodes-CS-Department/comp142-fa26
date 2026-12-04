package hearts;

import hearts.players.HamzaPlayer;
import hearts.players.HeartsBreaker;
import hearts.players.Mansurplayer;
import hearts.players.McGuirePlayer;
import hearts.players.NeelPlayer;
import hearts.players.NotSoIntelligentPlayer;
import hearts.players.Nyanyona;
import hearts.players.PeytonPlayer2;
import hearts.players.QueenDodgerPlayer;
import hearts.players.RakshaPlayer;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * A round-robin Hearts tournament, played without a window.
 *
 * <p>Every group of four entrants plays one match (to 100 points) in each of
 * the 6 different ways four players can sit around a table. So every entrant
 * plays every possible set of three opponents equally often, and sits to the
 * left and right of every other entrant equally often (which matters because
 * of passing).
 *
 * <p>Entrants are ranked by match wins; when players tie for the lowest
 * score, they split the win. Results go to the results/ folder next to this
 * file: every match (matches.csv), the standings (standings.csv), and a
 * graphic of the standings (standings.png).
 */
public class Tournament {

    /** The tournament entrants. */
    public static final List<Supplier<Player>> ENTRANTS = List.of(
            HamzaPlayer::new,
            HeartsBreaker::new,
            Mansurplayer::new,
            McGuirePlayer::new,
            NeelPlayer::new,
            NotSoIntelligentPlayer::new,
            Nyanyona::new,
            PeytonPlayer2::new,
            QueenDodgerPlayer::new,
            RakshaPlayer::new);

    /**
     * Matches run at the same time. Some players think until a deadline, so
     * this stays well below the number of processors to keep things fair.
     */
    private static final int THREADS =
            Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));

    /** One finished match. */
    static class MatchResult {
        int number;
        int[] seats = new int[4]; // entrant index in each seat
        int[] scores;
        boolean[] winners;
        int rounds;
        int[] timeouts = new int[4];
        int[] moons = new int[4];
        boolean[] disqualified = new boolean[4];
        double[] slowestMs = new double[4];
    }

    /** One entrant's totals across the tournament. */
    static class Standing {
        String name;
        int matches;
        double wins;
        double placeSum;
        long points;
        long rounds;
        int moons;
        int timeouts;
        int disqualifications;
        double slowestMs;

        double winPercent() {
            return 100.0 * wins / matches;
        }

        double averagePlace() {
            return placeSum / matches;
        }

        double pointsPerRound() {
            return (double) points / rounds;
        }
    }

    public static void main(String[] args) throws Exception {
        // Drawing the slides doesn't need a screen.
        System.setProperty("java.awt.headless", "true");

        if (args.length > 0 && args[0].equals("slides")) {
            // Redraw the slides from the last run's standings.csv.
            Path dir = resultsFolder();
            List<Standing> standings = readStandings(dir.resolve("standings.csv"));
            int matchCount = standings.stream().mapToInt(s -> s.matches).sum() / 4;
            Slides.writeAll(dir, standings, matchCount);
            System.out.println("Redrew the slides in " + dir.toAbsolutePath());
            return;
        }

        List<int[]> seatings = allSeatings(ENTRANTS.size());
        System.out.println(ENTRANTS.size() + " entrants, " + seatings.size()
                + " matches, " + THREADS + " at a time.");

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Future<MatchResult>> futures = new ArrayList<>();
        for (int i = 0; i < seatings.size(); i++) {
            int number = i;
            int[] seats = seatings.get(i);
            futures.add(pool.submit(() -> playMatch(number, seats)));
        }
        List<MatchResult> results = new ArrayList<>();
        long start = System.nanoTime();
        for (Future<MatchResult> future : futures) {
            results.add(future.get());
            if (results.size() % 60 == 0 || results.size() == futures.size()) {
                System.out.printf("  %d / %d matches (%.0f s)%n", results.size(),
                        futures.size(), (System.nanoTime() - start) / 1e9);
            }
        }
        pool.shutdown();

        List<Standing> standings = tally(results);
        printStandings(standings, results.size());

        Path dir = resultsFolder();
        Files.createDirectories(dir);
        writeMatches(dir.resolve("matches.csv"), results);
        writeStandings(dir.resolve("standings.csv"), standings);
        Slides.writeAll(dir, standings, results.size());
        System.out.println("Wrote results to " + dir.toAbsolutePath());
    }

    /** Reads standings back from a standings.csv written by writeStandings. */
    static List<Standing> readStandings(Path file) throws IOException {
        List<Standing> standings = new ArrayList<>();
        List<String> lines = Files.readAllLines(file);
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split(",");
            Standing s = new Standing();
            s.name = f[1];
            s.matches = Integer.parseInt(f[2]);
            s.wins = Double.parseDouble(f[3]);
            s.placeSum = Double.parseDouble(f[5]) * s.matches;
            s.points = Long.parseLong(f[11]);
            s.rounds = Long.parseLong(f[12]);
            s.moons = Integer.parseInt(f[7]);
            s.timeouts = Integer.parseInt(f[8]);
            s.slowestMs = Double.parseDouble(f[9]);
            s.disqualifications = Integer.parseInt(f[10]);
            standings.add(s);
        }
        return standings;
    }

    /**
     * Every group of 4 entrants, in each of its 6 seatings. The lowest
     * numbered entrant always sits in seat 0, and the other three fill seats
     * 1 to 3 in every order, which covers every distinct arrangement around
     * the table exactly once.
     */
    static List<int[]> allSeatings(int n) {
        int[][] orders = {{1, 2, 3}, {1, 3, 2}, {2, 1, 3}, {2, 3, 1}, {3, 1, 2}, {3, 2, 1}};
        List<int[]> result = new ArrayList<>();
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                for (int c = b + 1; c < n; c++) {
                    for (int d = c + 1; d < n; d++) {
                        int[] group = {a, b, c, d};
                        for (int[] order : orders) {
                            result.add(new int[]{group[0], group[order[0]],
                                group[order[1]], group[order[2]]});
                        }
                    }
                }
            }
        }
        return result;
    }

    static MatchResult playMatch(int number, int[] seats) {
        Player[] players = new Player[4];
        for (int s = 0; s < 4; s++) {
            players[s] = ENTRANTS.get(seats[s]).get();
        }
        // A fixed seed per match makes the whole tournament repeatable.
        Engine engine = new Engine(players, null, new Random(142_000L + number));
        engine.setVerbose(false);
        MatchResult r = new MatchResult();
        r.number = number;
        r.seats = seats.clone();
        r.scores = engine.playGame();
        r.winners = engine.getWinners();
        r.rounds = engine.getRoundsPlayed();
        for (int s = 0; s < 4; s++) {
            r.timeouts[s] = engine.getTimeouts(s);
            r.moons[s] = engine.getMoons(s);
            r.disqualified[s] = engine.isDisqualified(s);
            r.slowestMs[s] = engine.getSlowestMillis(s);
        }
        return r;
    }

    static List<Standing> tally(List<MatchResult> results) {
        List<Standing> standings = new ArrayList<>();
        for (Supplier<Player> entrant : ENTRANTS) {
            Standing s = new Standing();
            s.name = entrant.get().getClass().getSimpleName();
            standings.add(s);
        }
        for (MatchResult r : results) {
            int winnerCount = 0;
            for (boolean w : r.winners) {
                if (w) {
                    winnerCount++;
                }
            }
            for (int seat = 0; seat < 4; seat++) {
                Standing s = standings.get(r.seats[seat]);
                s.matches++;
                if (r.winners[seat]) {
                    s.wins += 1.0 / winnerCount;
                }
                s.placeSum += place(r.scores, seat);
                s.points += r.scores[seat];
                s.rounds += r.rounds;
                s.moons += r.moons[seat];
                s.timeouts += r.timeouts[seat];
                s.disqualifications += r.disqualified[seat] ? 1 : 0;
                s.slowestMs = Math.max(s.slowestMs, r.slowestMs[seat]);
            }
        }
        standings.sort((a, b) -> {
            if (a.wins != b.wins) {
                return Double.compare(b.wins, a.wins);
            }
            return Double.compare(a.averagePlace(), b.averagePlace());
        });
        return standings;
    }

    /** Finishing place (1 = lowest score); tied players share the average place. */
    static double place(int[] scores, int seat) {
        int better = 0;
        int tied = 0;
        for (int i = 0; i < 4; i++) {
            if (scores[i] < scores[seat]) {
                better++;
            } else if (scores[i] == scores[seat]) {
                tied++;
            }
        }
        return better + (tied + 1) / 2.0;
    }

    static void printStandings(List<Standing> standings, int matchCount) {
        System.out.println();
        System.out.printf("%-4s %-24s %7s %7s %6s %9s %6s %8s %6s %10s%n", "#", "Player",
                "Matches", "Wins", "Win %", "Avg place", "Pts/rd", "Moons", "Late", "Slowest");
        for (int i = 0; i < standings.size(); i++) {
            Standing s = standings.get(i);
            System.out.printf(Locale.US, "%-4d %-24s %7d %7.1f %5.1f%% %9.2f %6.2f %8d %6d %8.1fms%s%n",
                    i + 1, s.name, s.matches, s.wins, s.winPercent(), s.averagePlace(),
                    s.pointsPerRound(), s.moons, s.timeouts, s.slowestMs,
                    s.disqualifications > 0 ? "  DISQUALIFIED x" + s.disqualifications : "");
        }
        System.out.println("(Late = moves over " + Engine.TIME_LIMIT_MS
                + " ms, replaced by SimplePlayer's move.)");
    }

    static void writeMatches(Path file, List<MatchResult> results) throws IOException {
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            out.println("match,seat0,seat1,seat2,seat3,score0,score1,score2,score3,"
                    + "winners,rounds,timeouts,disqualified");
            for (MatchResult r : results) {
                StringBuilder line = new StringBuilder();
                line.append(r.number + 1);
                for (int seat : r.seats) {
                    line.append(',').append(name(seat));
                }
                for (int score : r.scores) {
                    line.append(',').append(score);
                }
                List<String> winners = new ArrayList<>();
                for (int s = 0; s < 4; s++) {
                    if (r.winners[s]) {
                        winners.add(name(r.seats[s]));
                    }
                }
                line.append(',').append(String.join(" & ", winners));
                line.append(',').append(r.rounds);
                line.append(',').append(Arrays.stream(r.timeouts).sum());
                boolean anyDisqualified = false;
                for (boolean d : r.disqualified) {
                    anyDisqualified |= d;
                }
                line.append(',').append(anyDisqualified ? "yes" : "no");
                out.println(line);
            }
        }
    }

    static void writeStandings(Path file, List<Standing> standings) throws IOException {
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            out.println("rank,player,matches,wins,win_percent,average_place,"
                    + "points_per_round,moons,late_moves,slowest_ms,disqualifications,"
                    + "total_points,total_rounds");
            for (int i = 0; i < standings.size(); i++) {
                Standing s = standings.get(i);
                out.printf(Locale.US, "%d,%s,%d,%.4f,%.2f,%.4f,%.3f,%d,%d,%.1f,%d,%d,%d%n",
                        i + 1, s.name, s.matches, s.wins, s.winPercent(), s.averagePlace(),
                        s.pointsPerRound(), s.moons, s.timeouts, s.slowestMs,
                        s.disqualifications, s.points, s.rounds);
            }
        }
    }

    private static String name(int entrant) {
        return ENTRANTS.get(entrant).get().getClass().getSimpleName();
    }

    /** The results folder inside the hearts folder, wherever this is run from. */
    private static Path resultsFolder() {
        Path here = Path.of("hearts");
        if (Files.isDirectory(here)) {
            return here.resolve("results");
        }
        return Path.of("results");
    }
}
