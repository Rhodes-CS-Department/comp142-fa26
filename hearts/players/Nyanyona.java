package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
built with Cline: Monte Carlo simulation, score-aware goals,
 * pass knowledge, opponent modeling, exact endgame search.
 */
public class Nyanyona implements Player {

    // Bit-board: index = suit.ordinal() * 13 + (rank - 2)
    private static final long ALL = (1L << 52) - 1;
    private static final long[] SUIT = new long[4];
    private static final int[] POINTS = new int[52];
    private static final int QS_IDX = Suit.SPADES.ordinal() * 13 + 10;
    private static final long QS_BIT = 1L << QS_IDX;
    private static final int C2_IDX = Suit.CLUBS.ordinal() * 13;
    private static final long C2_BIT = 1L << C2_IDX;
    private static final long HEART_MASK;

    static {
        for (int s = 0; s < 4; s++) {
            SUIT[s] = ((1L << 13) - 1) << (13 * s);
        }
        HEART_MASK = SUIT[Suit.HEARTS.ordinal()];
        for (int i = 0; i < 52; i++) {
            POINTS[i] = (i / 13 == Suit.HEARTS.ordinal() ? 1 : 0)
                      + (i == QS_IDX ? 13 : 0);
        }
    }
//TAKES CARD OBJECT like 10 of hearts and nverts it into ID NUMBER (0 TO 51)
//REVERSE 24>>card object
    private static int idx(Card c) {
        return c.getSuit().ordinal() * 13 + c.getRank() - 2;
    }

    private static Card card(int i) {
        return new Card(i % 13 + 2, Suit.values()[i / 13]);
    }

    // things i can infer from the game state, tracks if a player run out of suits when the lead card suit is hearts but the player used spades.
    private static class Info {
        int me;
        boolean[][] voided = new boolean[4][4];   //[seat][suit]
        int[] points = new int[4];                // penalty points so far
        Set<Card> seen = new HashSet<>();         // cards already played
        List<Card> unseen = new ArrayList<>();    //not played, and not in my hand
        int tricksPlayed;
    }
//
    private Info analyze(GameState s, List<Card> hand) {
        //gathering infor ab the game so far, who played what etc etc
        Info in = new Info();
        List<List<Card>> prev = s.previousTricks(); //easch trick has 4 cards in it
        List<Card> cur = s.currentTrick();
        int leader = s.getLeaderIndex();
        in.me = (leader + cur.size()) % 4;
        in.tricksPlayed = prev.size();

        // Rebuild earlier leaders backwards like in weak and strong induction where we have to take a step or two back.
        // i need to know who lead each trick to know who threw each card, someone who won the trick k, must be a leader of a trick k+1
        int n = prev.size();
        int[] leaders = new int[n];
        int next = leader;
        for (int k = n - 1; k >= 0; k--) {
            int w = Rules.trickWinner(prev.get(k));
            leaders[k] = ((next - w) % 4 + 4) % 4; //calculate who led the trick k
            next = leaders[k];
        }
        //replays the round from Trick 0 up to now
        for (int k = 0; k < n; k++) {
            record(in, prev.get(k), leaders[k]);
            int w = Rules.trickWinner(prev.get(k));
            in.points[(leaders[k] + w) % 4] += Rules.trickPoint(prev.get(k)); //calculates the penalty points in that trick
        }
        record(in, cur, leader);
//tracking nnseen cards
        for (Suit su : Suit.values()) {
            for (int r = 2; r <= 14; r++) {
                Card c = new Card(r, su);
                if (!in.seen.contains(c) && !hand.contains(c)) {
                    in.unseen.add(c);
                }
            }
        }
        return in;
    }
//updater
    private void record(Info in, List<Card> t, int leader) {
        if (t.isEmpty()) return;//if im the first player
        Suit lead = t.get(0).getSuit();
        for (int i = 0; i < t.size(); i++) {
            Card c = t.get(i);
            in.seen.add(c);
            //if the player is voided of the lead suit, update in void[][] to true
            if (i > 0 && c.getSuit() != lead) {
                in.voided[(leader + i) % 4][lead.ordinal()] = true;
            }
        }
    }

    //interface
    public boolean isHuman() {
        return false;
    }
//pick three the most dangerous cards using the passcore helper method
    public Card[] pass(GameState s, List<Card> hand) {
        // dump highest danger cards
        List<Card> pool = new ArrayList<>(hand); //copy of my handn
        Card[] out = new Card[3];
        for (int k = 0; k < 3; k++) {
            Card best = null;
            int bestScore = -1;
            for (Card c : pool) {
                int sc = passScore(c);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = c;
                }
            }
            out[k] = best;
            pool.remove(best); //need to remove so once the loop runs again we dont choose the saem card
        }
        return out;
    }

    private int passScore(Card c) {
        if (c.equals(new Card(12, Suit.SPADES))) return 200;
        if (c.getSuit() == Suit.SPADES && c.getRank() >= 13) return 150 + c.getRank();
        if (c.getSuit() == Suit.HEARTS) return c.getRank() >= 10 ? 100 + c.getRank() : 3 * c.getRank(); //ternary operator, 10 of hearts gets 110, J of hearts gets 111 etc
        return 4 * c.getRank();
    }

    public Card play(GameState s, List<Card> hand) {
        moveStart = System.nanoTime();
        if (hand.size() == 1) {
            // Last card of the hand: forced, but it's our only chance to
            // see how the hand ended and update the running game score.
            try {
                recordHandEnd(analyze(s, hand), s, hand.get(0));
            } catch (RuntimeException e) {
                java.util.Arrays.fill(gameTotals, 0);   // never cost us the move
            }
            return hand.get(0);
        }

        List<Card> legal = new ArrayList<>();
        for (Card c : hand) {
            if (Rules.playValid(s, hand, c)) legal.add(c);
        }
        if (legal.size() <= 1) return legal.get(0);

        Info in = analyze(s, hand);
        List<Card> trick = s.currentTrick();

        Card baseline = trick.isEmpty()
                ? lead(in, hand, legal)
                : follow(in, s, hand, legal, trick);
        return mcChoose(in, s, hand, legal, baseline);
    }

    private Card lead(Info in, List<Card> hand, List<Card> legal) {
        // Lead low non-heart, non-face card if possible.
        Card choice = null;
        for (Card c : legal) {
            if (c.getSuit() == Suit.HEARTS || c.getRank() >= 12) continue;
            if (choice == null || c.getRank() < choice.getRank()) choice = c;
        }
        if (choice != null) return choice;
        return lowestOf(legal);
    }

    private Card follow(Info in, GameState s, List<Card> hand,
                        List<Card> legal, List<Card> trick) {
        Suit leadSuit = trick.get(0).getSuit();
        List<Card> suited = new ArrayList<>();
        for (Card c : legal) {
            if (c.getSuit() == leadSuit) suited.add(c);
        }
        if (suited.isEmpty()) {
            // Void: dump QS if we have it, else highest heart, else highest card.
            for (Card c : legal) if (idx(c) == QS_IDX) return c;
            Card highHeart = null;
            for (Card c : legal) {
                if (c.getSuit() == Suit.HEARTS
                        && (highHeart == null || c.getRank() > highHeart.getRank())) {
                    highHeart = c;
                }
            }
            if (highHeart != null) return highHeart;
            return highestOf(legal);
        }
        boolean trickHasPoints = Rules.trickPoint(trick) > 0;
        if (!trickHasPoints) return lowestOf(suited);
        int highestPlayed = 0;
        for (Card c : trick) {
            if (c.getSuit() == leadSuit && c.getRank() > highestPlayed) {
                highestPlayed = c.getRank();
            }
        }
        Card duck = null;
        for (Card c : suited) {
            if (c.getRank() < highestPlayed) {
                if (duck == null || c.getRank() > duck.getRank()) duck = c;
            }
        }
        return duck != null ? duck : lowestOf(suited);
    }

    private Card lowestOf(List<Card> cards) {
        Card low = null;
        for (Card c : cards) if (low == null || c.getRank() < low.getRank()) low = c;
        return low;
    }

    private Card highestOf(List<Card> cards) {
        Card high = null;
        for (Card c : cards) if (high == null || c.getRank() > high.getRank()) high = c;
        return high;
    }

    // ---- STUBS for Part B (to be filled in by Cline) ----
    // These are here so the file compiles from day one.

    // ---- Fast rollout policy (bit-board only, no Card objects) ----

    private static final int SPADES = Suit.SPADES.ordinal();
    private static final int HEARTS = Suit.HEARTS.ordinal();
    private static final long KS_AS = (1L << (QS_IDX + 1)) | (1L << (QS_IDX + 2));

    /** Lowest-index card in a non-empty mask (lowest rank within one suit). */
    private static int lo(long m) {
        return Long.numberOfTrailingZeros(m);
    }

    /** Highest-index card in a non-empty mask (highest rank within one suit). */
    private static int hi(long m) {
        return 63 - Long.numberOfLeadingZeros(m);
    }

    /** Bits strictly below card i in the same suit. */
    private static long below(int i) {
        return SUIT[i / 13] & ((1L << i) - 1);
    }

    /** Bits strictly above card i in the same suit. */
    private static long above(int i) {
        return SUIT[i / 13] & ~((1L << (i + 1)) - 1);
    }

    /**
     * Super-fast heuristic used for every simulated player inside the
     * Monte Carlo rollouts. Always returns a legal card.
     *
     * @param hand   bit-board of the cards this player holds
     * @param tc     card indices (0..51) of the current trick, in play order
     * @param tn     how many entries of tc are used (0 = this player leads)
     * @param style  0 = avoid points (normal); 1 = shoot the moon (take everything)
     * @param played bit-board of cards already played this hand
     * @return index 0..51 of the card to play
     */
    private static int policy(long hand, int[] tc, int tn, int style, long played) {
        long gone = played | hand;
        for (int i = 0; i < tn; i++) gone |= 1L << tc[i];
        long out = ALL & ~gone;            // cards still hidden in other hands

        // ---------- Leading ----------
        if (tn == 0) {
            if ((hand & C2_BIT) != 0) return C2_IDX;   // forced by the rules
            return style == 1 ? leadMoon(hand, out) : leadSafe(hand, out);
        }

        // ---------- Following ----------
        int ls = tc[0] / 13;
        int win = tc[0];                   // current winning card
        int pts = 0;
        for (int i = 0; i < tn; i++) {
            int c = tc[i];
            pts += POINTS[c];
            if (c / 13 == ls && c > win) win = c;
        }

        long suited = hand & SUIT[ls];
        if (suited == 0) {
            return style == 1 ? discardMoon(hand) : discard(hand, out);
        }
        boolean last = tn == 3;
        long under = suited & below(win);  // cards that lose to the winner
        long over = suited & above(win);   // cards that would take the lead

        if (style == 1) {
            if (over == 0) return lo(suited);           // can't win: keep high cards
            return last ? lo(over) : hi(over);          // win as cheaply as is safe
        }

        // Someone already played K/A of spades: slip the queen underneath.
        if (ls == SPADES && (suited & QS_BIT) != 0 && win > QS_IDX) return QS_IDX;

        if (last && pts == 0) {
            // Clean trick and nobody plays after us: win it with the highest
            // card we can shed (never the queen).
            long safe = suited & ~QS_BIT;
            if (safe != 0) return hi(safe);
        }

        if (under != 0) {
            // Duck as high as possible so the dangerous cards go away.
            return hi(under);
        }

        // We are forced above the current winner.
        long noQ = suited & ~QS_BIT;
        if (noQ == 0) return QS_IDX;
        if (last) return hi(noQ);          // we win anyway: shed the biggest card
        return lo(noQ);                    // hope someone later overtakes us
    }

    /** Pick a lead that is unlikely to win, preferring suits that are safe. */
    private static int leadSafe(long hand, long out) {
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int s = 0; s < 4; s++) {
            long mine = hand & SUIT[s];
            if (mine == 0) continue;
            int c = lo(mine);
            int lowerOut = Long.bitCount(out & below(c));
            int higherOut = Long.bitCount(out & above(c));

            int score = lowerOut * 4 + (c % 13);
            if (higherOut == 0) score += 1000;            // we would surely win it
            if (s == HEARTS) score += 20;                  // gives points to the table
            if (s == SPADES) {
                if ((hand & QS_BIT) != 0) score += 60;     // protect our queen
                else if ((out & QS_BIT) != 0 && (hand & KS_AS) == 0) {
                    score -= 10;                           // smoke out the queen
                }
            }
            if (score < bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    /** Void in the led suit: get rid of the most dangerous card. */
    private static int discard(long hand, long out) {
        if ((hand & QS_BIT) != 0) return QS_IDX;
        if ((out & QS_BIT) != 0) {
            long hs = hand & KS_AS;
            if (hs != 0) return hi(hs);                    // K/A of spades catch the queen
        }
        long h = hand & HEART_MASK;
        if (h != 0) return hi(h);
        return highestRank(hand);
    }

    /** Moon lead: a guaranteed winner if we have one, else our biggest card. */
    private static int leadMoon(long hand, long out) {
        int best = -1;
        for (int s = 0; s < 4; s++) {
            long mine = hand & SUIT[s];
            if (mine == 0) continue;
            int c = hi(mine);
            if ((out & above(c)) == 0 && (best < 0 || c % 13 > best % 13)) best = c;
        }
        return best >= 0 ? best : highestRank(hand);
    }

    /** Moon discard: throw away a low card that carries no points. */
    private static int discardMoon(long hand) {
        long safe = hand & ~HEART_MASK & ~QS_BIT;
        long pool = safe != 0 ? safe : hand;
        int best = -1;
        for (int s = 0; s < 4; s++) {
            long m = pool & SUIT[s];
            if (m == 0) continue;
            int c = lo(m);
            if (best < 0 || c % 13 < best % 13) best = c;
        }
        return best;
    }

    /** Card with the highest rank across all suits (ties: later suit). */
    private static int highestRank(long hand) {
        int best = -1;
        for (int s = 0; s < 4; s++) {
            long m = hand & SUIT[s];
            if (m == 0) continue;
            int c = hi(m);
            if (best < 0 || c % 13 >= best % 13) best = c;
        }
        return best;
    }

    // ---- Simulation: play a hand out to the end ----

    // Scratch arrays, allocated once per player and reused by every
    // playout so the simulation loop never creates garbage.
    private final long[] rh = new long[4];     // working copy of the hands
    private final int[] rtc = new int[4];      // working copy of the trick
    private final int[] rpts = new int[4];     // working copy of the points

    /**
     * Plays the rest of the hand with {@link #policy} choosing every card.
     * The caller's arrays are copied into scratch space and never modified,
     * so the same dealt hands can be replayed for each candidate move.
     *
     * @param hands  bit-board hand of each seat (cards not yet played)
     * @param tc     cards already in the current trick, in play order
     * @param tn     how many cards are in tc (0..3)
     * @param leader seat that led the current trick
     * @param pts    penalty points each seat has taken so far this hand
     * @param played bit-board of cards in completed tricks
     * @param styles policy style for each seat (0 = avoid points, 1 = moon)
     * @return final points for this hand, after the shoot-the-moon rule;
     *         this is the scratch array, so copy it before the next playout
     */
    private int[] playOut(long[] hands, int[] tc, int tn, int leader,
                          int[] pts, long played, int[] styles) {
        long[] h = rh;
        int[] t = rtc;
        int[] p = rpts;
        for (int i = 0; i < 4; i++) {
            h[i] = hands[i];
            p[i] = pts[i];
        }
        for (int i = 0; i < tn; i++) t[i] = tc[i];

        int n = tn;
        int ld = leader;
        long gone = played;
        while (true) {
            // Finish the current trick.
            while (n < 4) {
                int seat = (ld + n) & 3;
                int c = policy(h[seat], t, n, styles[seat], gone);
                h[seat] &= ~(1L << c);
                t[n++] = c;
            }

            // Score it: highest card of the led suit wins.
            int ls = t[0] / 13;
            int w = 0;
            int trickPts = 0;
            for (int k = 0; k < 4; k++) {
                int c = t[k];
                trickPts += POINTS[c];
                gone |= 1L << c;
                if (k > 0 && c / 13 == ls && c > t[w]) w = k;
            }
            ld = (ld + w) & 3;
            p[ld] += trickPts;
            n = 0;

            // Every seat holds the same number of cards after a full trick.
            if (h[ld] == 0) break;
        }

        // Shooting the moon: whoever took all 26 gets 0, everyone else 26.
        for (int i = 0; i < 4; i++) {
            if (p[i] == 26) {
                for (int j = 0; j < 4; j++) p[j] = 26;
                p[i] = 0;
                break;
            }
        }
        return p;
    }

    // ---- Random numbers (xorshift: much cheaper than java.util.Random) ----

    private long rng = System.nanoTime() ^ 0x9E3779B97F4A7C15L;

    private long nextLong() {
        rng ^= rng << 13;
        rng ^= rng >>> 7;
        rng ^= rng << 17;
        return rng;
    }

    /** Uniform random int in [0, n). */
    private int nextInt(int n) {
        return (int) ((nextLong() >>> 33) % n);
    }

    // ---- Sampler: deal the unseen cards to the three opponents ----

    private static final int MAX_TRIES = 24;

    /**
     * Deals the unseen cards randomly to the opponents so that every seat
     * gets exactly the right number of cards and nobody gets a suit they
     * have shown out of. All arrays are allocated once and reused.
     */
    private class Sampler {
        final long[] hands = new long[4];          // result, bit-board per seat
        private final int[] need = new int[4];     // cards each seat must get
        private final int[] left = new int[4];     // room left during a deal
        private final int[] cards = new int[52];   // unseen cards, shuffled
        private int nCards;
        private int me;
        private long myHand;
        private boolean[][] voided;
        private boolean constrained;               // any void info at all?

        /** Prepare for a new decision. counts[me] is ignored. */
        void setup(long unseen, int me, long myHand, int[] counts,
                   boolean[][] voided) {
            this.me = me;
            this.myHand = myHand;
            this.voided = voided;
            nCards = 0;
            for (long m = unseen; m != 0; m &= m - 1) {
                cards[nCards++] = Long.numberOfTrailingZeros(m);
            }
            constrained = false;
            for (int seat = 0; seat < 4; seat++) {
                need[seat] = seat == me ? 0 : counts[seat];
                if (seat == me) continue;
                for (int su = 0; su < 4; su++) {
                    if (voided[seat][su]) constrained = true;
                }
            }
        }

        /**
         * Fills {@link #hands}. Returns true if every void was respected,
         * false if it had to relax the void rules after MAX_TRIES failures.
         */
        boolean deal() {
            for (int t = 0; t < MAX_TRIES; t++) {
                if (tryDeal(true)) return true;
                if (!constrained) return true;     // can't fail without voids
            }
            tryDeal(false);
            return false;
        }

        private boolean tryDeal(boolean strict) {
            // Fisher-Yates shuffle of the unseen cards.
            for (int i = nCards - 1; i > 0; i--) {
                int j = nextInt(i + 1);
                int x = cards[i];
                cards[i] = cards[j];
                cards[j] = x;
            }
            for (int seat = 0; seat < 4; seat++) {
                left[seat] = need[seat];
                hands[seat] = 0;
            }
            hands[me] = myHand;

            // Pass 0 deals cards of suits someone is void in (the hard ones),
            // pass 1 deals everything else.
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < nCards; i++) {
                    int c = cards[i];
                    int su = c / 13;
                    boolean hard = isHard(su);
                    if ((pass == 0) != hard) continue;
                    int seat = pickSeat(su, true);
                    if (seat < 0) {
                        if (strict) return false;
                        seat = pickSeat(su, false);  // relaxed: ignore voids
                    }
                    hands[seat] |= 1L << c;
                    left[seat]--;
                }
            }
            return true;
        }

        private boolean isHard(int su) {
            for (int seat = 0; seat < 4; seat++) {
                if (seat != me && voided[seat][su]) return true;
            }
            return false;
        }

        /**
         * Random seat with room left, weighted by how much room it has
         * (this keeps the deal close to uniform). -1 if none qualifies.
         */
        private int pickSeat(int su, boolean respectVoids) {
            int total = 0;
            for (int seat = 0; seat < 4; seat++) {
                if (ok(seat, su, respectVoids)) total += left[seat];
            }
            if (total == 0) return -1;
            int r = nextInt(total);
            for (int seat = 0; seat < 4; seat++) {
                if (!ok(seat, su, respectVoids)) continue;
                r -= left[seat];
                if (r < 0) return seat;
            }
            return -1;
        }

        private boolean ok(int seat, int su, boolean respectVoids) {
            return seat != me && left[seat] > 0
                    && !(respectVoids && voided[seat][su]);
        }
    }

    private final Sampler sampler = new Sampler();

    // ---- Opponent styles inside the simulation ----

    private static final double MOON_STYLE_PROB = 0.10;

    /**
     * Style for one simulated opponent: usually 0 (avoid points), sometimes
     * 1 (going for the moon). Moon style is only possible while that seat
     * is the only one who has taken points, because once two players have
     * points nobody can shoot the moon.
     */
    private int drawStyle(int seat, int[] pts) {
        for (int j = 0; j < 4; j++) {
            if (j != seat && pts[j] > 0) return 0;
        }
        return (nextLong() >>> 11) * 0x1.0p-53 < MOON_STYLE_PROB ? 1 : 0;
    }

    // ---- Monte Carlo decision ----

    private static final int MIN_SAMPLES = 10;
    private static final int MAX_SAMPLES = 5000;
    private static final double K_CONF = 1.0;     // how many std errors to demand
    private static final long HARD_STOP_NS = 85_000_000L;  // never exceed 85 ms
    private long timeBudgetNs = 40_000_000L;       // 40 ms per decision
    private long moveStart;                        // set at the top of play()

    // Scratch space for mcChoose (a hand has at most 13 legal cards).
    private final int[] counts = new int[4];
    private final int[] simTrick = new int[4];
    private final int[] simStyles = new int[4];
    private final int[] cand = new int[13];
    private final double[] util = new double[13];  // this sample's utilities
    private final double[] sumD = new double[13];  // sum of paired differences
    private final double[] sumD2 = new double[13]; // sum of squared differences

    // ---- Running game score (the engine never tells us, so we track it) ----

    private static final double TEMPERATURE = 10.0;
    private final double[] gameTotals = new double[4];   // totals before this hand

    /**
     * Called on our last (forced) card of a hand. Works out every seat's
     * points for the hand and adds them to gameTotals. The 13th trick is
     * reconstructed: the unseen cards are exactly the cards of the players
     * still to play after us.
     */
    private void recordHandEnd(Info in, GameState s, Card mine) {
        List<Card> cur = s.currentTrick();
        int tn = cur.size();
        int leader = s.getLeaderIndex();
        double[] hp = new double[4];
        for (int j = 0; j < 4; j++) hp[j] = in.points[j];

        List<Card> last = new ArrayList<>(cur);
        last.add(mine);
        last.addAll(in.unseen);
        int trickPts = Rules.trickPoint(last);

        // Highest card of the led suit among the cards we can place.
        Suit ls = last.get(0).getSuit();
        int bestKnown = -1;           // trick position of best known card
        for (int i = 0; i <= tn; i++) {
            Card c = last.get(i);
            if (c.getSuit() == ls && (bestKnown < 0
                    || c.getRank() > last.get(bestKnown).getRank())) {
                bestKnown = i;
            }
        }
        Card bestUnseen = null;
        for (Card c : in.unseen) {
            if (c.getSuit() == ls && (bestUnseen == null
                    || c.getRank() > bestUnseen.getRank())) {
                bestUnseen = c;
            }
        }

        // Possible winners of the last trick. Usually exactly one; if the
        // winning card is hidden among two or more later players, each one
        // who isn't void in the led suit is equally likely to hold it.
        boolean[] mayWin = new boolean[4];
        int nWin = 0;
        if (bestUnseen == null
                || bestUnseen.getRank() < last.get(bestKnown).getRank()) {
            mayWin[(leader + bestKnown) % 4] = true;
            nWin = 1;
        } else {
            for (int pos = tn + 1; pos < 4; pos++) {
                int seat = (leader + pos) % 4;
                if (!in.voided[seat][ls.ordinal()]) {
                    mayWin[seat] = true;
                    nWin++;
                }
            }
            if (nWin == 0) {                       // inconsistent info: anyone after us
                for (int pos = tn + 1; pos < 4; pos++) {
                    mayWin[(leader + pos) % 4] = true;
                    nWin++;
                }
            }
        }

        // Average the hand result over the possible winners, applying the
        // moon rule inside each case so a hidden moon isn't averaged away.
        double[] avg = new double[4];
        for (int w = 0; w < 4; w++) {
            if (!mayWin[w]) continue;
            double[] cs = hp.clone();
            cs[w] += trickPts;
            for (int j = 0; j < 4; j++) {
                if (cs[j] == 26) {                 // shooting the moon (correct rule)
                    for (int i = 0; i < 4; i++) cs[i] = 26;
                    cs[j] = 0;
                    break;
                }
            }
            for (int j = 0; j < 4; j++) avg[j] += cs[j] / nWin;
        }

        boolean over = false;
        for (int j = 0; j < 4; j++) {
            gameTotals[j] += avg[j];
            if (gameTotals[j] >= 100) over = true;
        }
        if (over) java.util.Arrays.fill(gameTotals, 0);  // next game starts fresh
    }

    /**
     * How good a simulated hand result is for me, between 0 and 1: my share
     * of a softmax over everyone's projected totals (lower total = better).
     * Equals 1 / (1 + sum over opponents of exp((mine - theirs) / T)), so
     * falling behind the leader hurts and pushing points onto them helps.
     */
    private double utility(int me, int[] handPts) {
        double mine = gameTotals[me] + handPts[me];
        double denom = 1.0;
        for (int j = 0; j < 4; j++) {
            if (j == me) continue;
            double theirs = gameTotals[j] + handPts[j];
            denom += Math.exp((mine - theirs) / TEMPERATURE);
        }
        return 1.0 / denom;
    }

    /**
     * Plays each legal card in many random deals of the unseen cards and
     * scores each result with {@link #utility}. Compares every candidate to
     * the baseline deal by deal (paired), and returns the baseline unless
     * some card's average improvement beats K_CONF standard errors.
     */
    private Card mcChoose(Info in, GameState s, List<Card> hand,
                          List<Card> legal, Card baseline) {
        long start = moveStart;
        int me = in.me;
        int leader = s.getLeaderIndex();
        List<Card> cur = s.currentTrick();
        int tn = cur.size();

        // Translate the game into bit-boards.
        long myBits = 0;
        for (Card c : hand) myBits |= 1L << idx(c);
        long trickBits = 0;
        for (int i = 0; i < tn; i++) {
            simTrick[i] = idx(cur.get(i));
            trickBits |= 1L << simTrick[i];
        }
        long played = 0;
        for (Card c : in.seen) played |= 1L << idx(c);
        played &= ~trickBits;                       // completed tricks only
        long unseen = ALL & ~played & ~trickBits & ~myBits;

        // Seats that already played in this trick hold one card less than me.
        int total = 0;
        for (int pos = 0; pos < 4; pos++) {
            int seat = (leader + pos) % 4;
            if (seat == me) continue;
            counts[seat] = pos < tn ? hand.size() - 1 : hand.size();
            total += counts[seat];
        }
        if (total != Long.bitCount(unseen)) return baseline;  // shouldn't happen

        int k = legal.size();
        int baseIdx = -1;
        for (int i = 0; i < k; i++) {
            cand[i] = idx(legal.get(i));
            sumD[i] = 0;
            sumD2[i] = 0;
            if (legal.get(i).equals(baseline)) baseIdx = i;
        }
        if (baseIdx < 0) return baseline;

        sampler.setup(unseen, me, myBits, counts, in.voided);
        long[] hands = sampler.hands;
        int n = 0;
        boolean hardStop = false;
        while (n < MAX_SAMPLES && !hardStop) {
            if (n >= MIN_SAMPLES && System.nanoTime() - start > timeBudgetNs) break;

            sampler.deal();
            boolean moonUsed = false;               // at most one moon-shooter
            for (int seat = 0; seat < 4; seat++) {
                int st = 0;
                if (seat != me && !moonUsed) st = drawStyle(seat, in.points);
                if (st == 1) moonUsed = true;
                simStyles[seat] = st;
            }

            // Same deal for every candidate, so they are compared fairly.
            for (int i = 0; i < k; i++) {
                if (System.nanoTime() - start > HARD_STOP_NS) {
                    hardStop = true;               // drop this partial sample
                    break;
                }
                int c = cand[i];
                hands[me] = myBits & ~(1L << c);
                simTrick[tn] = c;
                util[i] = utility(me, playOut(hands, simTrick, tn + 1, leader,
                                              in.points, played, simStyles));
            }
            if (hardStop) break;

            // One paired observation per candidate: how much better than
            // the baseline it did on this exact deal.
            for (int i = 0; i < k; i++) {
                double d = util[i] - util[baseIdx];
                sumD[i] += d;
                sumD2[i] += d * d;
            }
            n++;
        }
        if (n < 2) return baseline;                 // not enough data to judge

        // Override the baseline only when the average improvement is
        // comfortably larger than its own noise.
        int best = baseIdx;
        double bestMargin = 0;
        for (int i = 0; i < k; i++) {
            if (i == baseIdx) continue;
            double mean = sumD[i] / n;
            double var = Math.max(0, sumD2[i] / n - mean * mean) * n / (n - 1);
            double stderr = Math.sqrt(var / n);
            double margin = mean - K_CONF * stderr;
            if (margin > bestMargin) {
                bestMargin = margin;
                best = i;
            }
        }
        return legal.get(best);
    }
}