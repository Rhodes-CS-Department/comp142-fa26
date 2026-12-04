package hearts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Previews the match animation, for trying out the GUI. Pass any of these
 * words as program arguments (in VS Code: Run > Run with arguments, or
 * add "args" to a launch configuration):
 *
 * <ul>
 *   <li>(nothing): one game; the first round at watching speed, then fast</li>
 *   <li>{@code watch}: every round at 0.5 s per card</li>
 *   <li>{@code brisk}: every round at ~0.1 s per card, pausing on each finished trick</li>
 *   <li>{@code fast}: every round fast</li>
 *   <li>{@code 3} (any number): a series of that many games, at the chosen pace;
 *       with no pace given, the first round is at watching speed and the rest fast</li>
 *   <li>{@code final}: the real finalists, in random seats</li>
 *   <li>{@code human}: you play in the bottom seat by clicking cards</li>
 * </ul>
 *
 * <p>For example, {@code brisk 3 final} previews the final as a best-of-3
 * series at brisk speed. Without {@code final}, the computer players are
 * chosen at random from the tournament entrants.
 */
public class MatchPreview {

    public static void main(String[] args) {
        Pace pace = null;
        int games = 1;
        boolean useFinalists = false;
        boolean includeHuman = false;
        for (String arg : args) {
            switch (arg.toLowerCase()) {
                case "watch":
                    pace = Pace.WATCH;
                    break;
                case "brisk":
                    pace = Pace.BRISK;
                    break;
                case "fast":
                    pace = Pace.FAST;
                    break;
                case "final":
                    useFinalists = true;
                    break;
                case "human":
                    includeHuman = true;
                    break;
                default:
                    if (arg.matches("\\d+")) {
                        games = Integer.parseInt(arg);
                    } else {
                        System.out.println("Ignoring unknown argument: " + arg);
                    }
            }
        }

        List<Supplier<Player>> seats;
        if (useFinalists) {
            seats = Match.finalists();
        } else {
            seats = new ArrayList<>(Tournament.ENTRANTS);
            Collections.shuffle(seats);
            seats = new ArrayList<>(seats.subList(0, 4));
        }
        if (includeHuman) {
            seats.set(0, HumanPlayer::new);
        }

        if (games == 1 && pace == null) {
            // The default: watch the first round, then speed through.
            Player[] players = new Player[4];
            for (int i = 0; i < 4; i++) {
                players[i] = seats.get(i).get();
            }
            Match.watch(players);
        } else if (pace == null) {
            // A series: the very first round at watching speed, then fast.
            Match.playSeries(seats, games, 1);
        } else {
            Match.playSeries(seats, games, pace);
        }
    }
}
