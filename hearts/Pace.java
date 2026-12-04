package hearts;

/**
 * How long the GUI spends on each part of the game, in milliseconds.
 *
 * <p>WATCH is slow enough for a room to follow every card (two cards a
 * second). BRISK plays cards quickly but holds each finished trick so the
 * room can see who won it. FAST speeds through a match but still stops briefly on the
 * moments that matter: points being taken, the queen of spades, and
 * the end of each round. SUSPENSE is used instead of FAST while someone
 * looks like they're shooting the moon.
 */
public class Pace {
    /** Time for a played card to slide from the hand to the table. */
    public final int cardSlide;
    /** Time a newly played card stays still before the next player goes. */
    public final int cardHold;
    /** Time a finished trick with no points stays on the table. */
    public final int trickPause;
    /** Time a finished trick with points stays on the table. */
    public final int pointsTrickPause;
    /** Time for a finished trick to slide to the player who won it. */
    public final int trickSweep;
    /** Time each player's chosen pass cards are shown before they move. */
    public final int passShow;
    /** Time for passed cards to slide to their new owner. */
    public final int passMove;
    /** Time the cards a player just received stay highlighted. */
    public final int passReceived;
    /** Time the "Round N" banner is shown. */
    public final int roundStart;
    /** Time the end-of-round summary is shown. */
    public final int roundEnd;
    /** Extra time for a callout like "Queen of spades!". */
    public final int callout;
    /** Time the "shot the moon" banner is shown. */
    public final int moon;

    public Pace(int cardSlide, int cardHold, int trickPause, int pointsTrickPause,
            int trickSweep, int passShow, int passMove, int passReceived,
            int roundStart, int roundEnd, int callout, int moon) {
        this.cardSlide = cardSlide;
        this.cardHold = cardHold;
        this.trickPause = trickPause;
        this.pointsTrickPause = pointsTrickPause;
        this.trickSweep = trickSweep;
        this.passShow = passShow;
        this.passMove = passMove;
        this.passReceived = passReceived;
        this.roundStart = roundStart;
        this.roundEnd = roundEnd;
        this.callout = callout;
        this.moon = moon;
    }

    /** Two cards a second, with time to see who takes each trick. */
    public static final Pace WATCH = new Pace(
            200, 300,       // card: slide, hold (0.5 s per card)
            700, 1200, 350, // trick: pause, pause with points, sweep
            1800, 700, 1500, // pass: show, move, received
            1800, 4000,     // round: start banner, end summary
            1200, 4500);    // callout, moon

    /**
     * About 0.1 s per card, then the finished trick (with its winner
     * highlighted) stays up for 0.8 s, or 1 s when it has points.
     */
    public static final Pace BRISK = new Pace(
            50, 50,
            800, 1000, 220,
            1200, 450, 1000,
            1200, 3000,
            900, 4000);

    /** Speeds through, but pauses on points, the queen, and round ends. */
    public static final Pace FAST = new Pace(
            40, 40,
            60, 300, 120,
            450, 250, 450,
            500, 1500,
            600, 4000);

    /** Used instead of FAST while a moon shot is in progress. */
    public static final Pace SUSPENSE = new Pace(
            120, 220,
            350, 700, 250,
            600, 250, 600,
            700, 2200,
            1000, 4500);
}
