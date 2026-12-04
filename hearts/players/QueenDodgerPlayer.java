package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A Hearts player that combines card counting with Monte Carlo simulation.
 *
 * <p>Passing: scores each card by how dangerous it is to keep (the queen of
 * spades, high spades that could catch her, high hearts, short suits we can
 * empty) and passes the three most dangerous.
 *
 * <p>Playing: reconstructs everything that has happened this hand from the
 * GameState (who played what, who is out of which suit, where our passed
 * cards went). Then, for a fixed time budget, it repeatedly deals the unseen
 * cards to the other players in a way consistent with that knowledge, plays
 * the rest of the hand out with a sensible heuristic for every card we could
 * play now, and picks the card with the best average result.
 *
 * <p>Every card it returns is checked with Rules.playValid, so it never
 * makes an illegal move. If anything goes wrong in the search, it falls back
 * to a fast heuristic.
 */
public class QueenDodgerPlayer implements Player {

    /** Thinking time per move. Keeps every move far below one second. */
    // Instructor change: lowered from the submitted 150 ms (150_000_000L) so
    // that moves fit the tournament's 0.1-second limit.
    private static final long TIME_BUDGET_NANOS = 85_000_000L;
    private static final int MAX_WORLDS = 20000;

    // Cards are numbered 0..51 as suit * 13 + (rank - 2), with suits in
    // Suit enum order: CLUBS, DIAMONDS, SPADES, HEARTS. A hand is a long
    // bitmask with one bit per card.
    private static final int SPADES = 2;
    private static final int HEARTS = 3;
    private static final int TWO_OF_CLUBS = 0;
    private static final int QUEEN_OF_SPADES = SPADES * 13 + 10;
    private static final int KING_OF_SPADES = SPADES * 13 + 11;
    private static final int ACE_OF_SPADES = SPADES * 13 + 12;
    private static final long ALL_CARDS = (1L << 52) - 1;
    private static final long[] SUIT_MASK = {
        0x1FFFL, 0x1FFFL << 13, 0x1FFFL << 26, 0x1FFFL << 39
    };
    private static final int[] PASS_OFFSET_BY_HAND = {1, 3, 2, 0};

    private final Random random = new Random();

    // What we know about passing, used to place our passed cards in the
    // receiver's hand during simulation.
    private long passedMask;
    private boolean passedSinceLastHand;
    private int handIndex = -1;
    private int passOffset;          // 0 means no pass / unknown
    private boolean passInfoTrusted;

    public QueenDodgerPlayer() {
    }

    public boolean isHuman() {
        return false;
    }

    // ------------------------------------------------------------------
    // Passing
    // ------------------------------------------------------------------

    public Card[] pass(GameState s, List<Card> hand) {
        Card[] result = null;
        try {
            result = choosePass(hand);
        } catch (RuntimeException e) {
            result = null;
        }
        if (!isValidPass(hand, result)) {
            result = new Card[]{hand.get(hand.size() - 1),
                hand.get(hand.size() - 2), hand.get(hand.size() - 3)};
        }
        passedMask = 0;
        for (Card c : result) {
            passedMask |= 1L << index(c);
        }
        passedSinceLastHand = true;
        return result;
    }

    private Card[] choosePass(List<Card> hand) {
        int[] suitCount = new int[4];
        int lowSpades = 0;
        boolean hasQueen = false;
        for (Card c : hand) {
            suitCount[c.getSuit().ordinal()]++;
            if (c.getSuit() == Suit.SPADES) {
                if (c.getRank() < 12) {
                    lowSpades++;
                } else if (c.getRank() == 12) {
                    hasQueen = true;
                }
            }
        }
        // Keep the queen only when we have enough low spades to hide behind.
        boolean passQueen = hasQueen && lowSpades < 4;

        List<Card> cards = new ArrayList<>(hand);
        double[] score = new double[cards.size()];
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            int rank = c.getRank();
            int suit = c.getSuit().ordinal();
            double sc = rank;
            if (suit == HEARTS) {
                sc += 4;
                if (rank >= 11) {
                    sc += 6;
                }
            } else if (suit == SPADES) {
                if (rank == 12) {
                    sc = passQueen ? 100 : -100;
                } else if (rank >= 13) {
                    // Ace/king of spades catch the queen when spades are led.
                    if ((!hasQueen || passQueen) && lowSpades < 3) {
                        sc += 40;
                    }
                } else {
                    sc -= 15; // low spades protect us; keep them
                }
            } else if (suitCount[suit] <= 2) {
                sc += 12; // help empty a short minor suit
            }
            score[i] = sc;
        }

        Card[] result = new Card[3];
        boolean[] taken = new boolean[cards.size()];
        for (int k = 0; k < 3; k++) {
            int best = -1;
            for (int i = 0; i < cards.size(); i++) {
                if (!taken[i] && (best == -1 || score[i] > score[best])) {
                    best = i;
                }
            }
            taken[best] = true;
            result[k] = cards.get(best);
        }
        return result;
    }

    private boolean isValidPass(List<Card> hand, Card[] cards) {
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

    // ------------------------------------------------------------------
    // Playing
    // ------------------------------------------------------------------

    public Card play(GameState s, List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (Card c : hand) {
            if (Rules.playValid(s, hand, c)) {
                legal.add(c);
            }
        }
        if (legal.isEmpty()) {
            return hand.isEmpty() ? null : hand.get(0);
        }

        if (s.previousTricks().isEmpty() && hand.size() == 13) {
            startNewHand();
        }
        if (legal.size() == 1) {
            return legal.get(0);
        }

        Card choice = null;
        try {
            choice = search(s, hand, legal);
        } catch (RuntimeException e) {
            choice = null;
        }
        if (choice == null) {
            try {
                choice = heuristicChoice(s, hand, legal);
            } catch (RuntimeException e) {
                choice = null;
            }
        }
        if (choice == null || !legal.contains(choice)) {
            choice = legal.get(0);
        }
        return choice;
    }

    /** Called on our first play of each hand to work out where our pass went. */
    private void startNewHand() {
        handIndex++;
        boolean passed = passedSinceLastHand;
        passedSinceLastHand = false;
        int m = handIndex % 4;
        if (passed && m == 3) {
            // A pass on what should be a no-pass hand: a new game began.
            handIndex = 0;
            m = 0;
        } else if (!passed && m != 3) {
            // No pass, so this must be a no-pass hand; resync.
            handIndex += 3 - m;
            m = 3;
        }
        passOffset = passed ? PASS_OFFSET_BY_HAND[m] : 0;
        passInfoTrusted = passed && passOffset != 0;
        if (!passed) {
            passedMask = 0;
        }
    }

    /** Everything we can deduce about the hand so far. */
    private static class Situation {
        int me;
        int leader;
        long myHand;
        long unseen;
        int[] need = new int[4];          // cards each other seat still holds
        boolean[][] isVoid = new boolean[4][4];
        long[] known = new long[4];       // cards we know a seat holds
        int[] points = new int[4];        // points taken so far this hand
        int[] trick = new int[4];
        int trickLength;
    }

    private Situation analyze(GameState s, List<Card> hand) {
        List<List<Card>> prev = s.previousTricks();
        List<Card> current = s.currentTrick();
        int leader = s.getLeaderIndex();
        int done = prev.size();

        Situation sit = new Situation();
        sit.me = (leader + current.size()) % 4;
        sit.leader = leader;
        sit.myHand = maskOf(hand);
        if (Long.bitCount(sit.myHand) != 13 - done) {
            return null;
        }

        // Work out who led the first trick, then replay the hand.
        int winnerOffsets = 0;
        for (List<Card> t : prev) {
            if (t.size() != 4) {
                return null;
            }
            winnerOffsets += Rules.trickWinner(t);
        }
        int lead = ((leader - winnerOffsets) % 4 + 4) % 4;

        int[] playedBy = new int[52];
        java.util.Arrays.fill(playedBy, -1);
        long played = 0;
        for (List<Card> t : prev) {
            int leadSuit = t.get(0).getSuit().ordinal();
            for (int i = 0; i < 4; i++) {
                int seat = (lead + i) % 4;
                int c = index(t.get(i));
                if (c / 13 != leadSuit) {
                    sit.isVoid[seat][leadSuit] = true;
                }
                playedBy[c] = seat;
                played |= 1L << c;
            }
            int winner = (lead + Rules.trickWinner(t)) % 4;
            sit.points[winner] += Rules.trickPoint(t);
            lead = winner;
        }
        if (lead != leader) {
            return null;
        }

        boolean[] playedThisTrick = new boolean[4];
        for (int i = 0; i < current.size(); i++) {
            int seat = (leader + i) % 4;
            int c = index(current.get(i));
            if (c / 13 != current.get(0).getSuit().ordinal()) {
                sit.isVoid[seat][current.get(0).getSuit().ordinal()] = true;
            }
            playedBy[c] = seat;
            played |= 1L << c;
            playedThisTrick[seat] = true;
            sit.trick[i] = c;
        }
        sit.trickLength = current.size();

        sit.unseen = ALL_CARDS & ~played & ~sit.myHand;
        int total = 0;
        for (int seat = 0; seat < 4; seat++) {
            if (seat != sit.me) {
                sit.need[seat] = 13 - done - (playedThisTrick[seat] ? 1 : 0);
                total += sit.need[seat];
            }
        }
        if (total != Long.bitCount(sit.unseen)) {
            return null;
        }

        // Our passed cards are in the receiver's hand unless played.
        if (passInfoTrusted && passOffset != 0) {
            int receiver = (sit.me + passOffset) % 4;
            long known = 0;
            boolean ok = true;
            for (int c = 0; c < 52 && ok; c++) {
                if ((passedMask >> c & 1L) == 0) {
                    continue;
                }
                if (playedBy[c] >= 0) {
                    if (playedBy[c] != receiver) {
                        ok = false;
                    }
                } else if ((sit.unseen >> c & 1L) == 0
                        || sit.isVoid[receiver][c / 13]) {
                    ok = false;
                } else {
                    known |= 1L << c;
                }
            }
            if (ok && Long.bitCount(known) <= sit.need[receiver]) {
                sit.known[receiver] = known;
            } else {
                passInfoTrusted = false;
            }
        }
        return sit;
    }

    private Card search(GameState s, List<Card> hand, List<Card> legal) {
        long start = System.nanoTime();
        Situation sit = analyze(s, hand);
        if (sit == null) {
            return null;
        }

        int k = legal.size();
        int[] candidates = new int[k];
        for (int j = 0; j < k; j++) {
            candidates[j] = index(legal.get(j));
        }

        double[] total = new double[k];
        int worlds = 0;
        int failures = 0;
        long deadline = start + TIME_BUDGET_NANOS;
        while (worlds < MAX_WORLDS && System.nanoTime() < deadline) {
            long[] world = sampleWorld(sit);
            if (world == null) {
                if (++failures > 100) {
                    break;
                }
                continue;
            }
            world[sit.me] = sit.myHand;
            for (int j = 0; j < k; j++) {
                total[j] += rollout(world, sit, candidates[j]);
            }
            worlds++;
        }
        if (worlds == 0) {
            return null;
        }

        int best = 0;
        for (int j = 1; j < k; j++) {
            if (total[j] < total[best]) {
                best = j;
            }
        }
        return legal.get(best);
    }

    /**
     * Deals the unseen cards to the other three seats, respecting known
     * voids and known cards. Returns null if it couldn't find a deal.
     */
    private long[] sampleWorld(Situation sit) {
        for (int attempt = 0; attempt < 12; attempt++) {
            long[] world = tryDeal(sit, attempt < 10);
            if (world != null) {
                return world;
            }
        }
        return null;
    }

    private long[] tryDeal(Situation sit, boolean respectVoids) {
        long[] hands = new long[4];
        int[] room = new int[4];
        long knownAll = 0;
        for (int seat = 0; seat < 4; seat++) {
            if (seat == sit.me) {
                continue;
            }
            hands[seat] = sit.known[seat];
            knownAll |= sit.known[seat];
            room[seat] = sit.need[seat] - Long.bitCount(sit.known[seat]);
        }

        long pool = sit.unseen & ~knownAll;
        int n = Long.bitCount(pool);
        int[] cards = new int[n];
        int[] options = new int[n];
        int idx = 0;
        while (pool != 0) {
            int c = Long.numberOfTrailingZeros(pool);
            pool &= pool - 1;
            cards[idx] = c;
            int count = 0;
            for (int seat = 0; seat < 4; seat++) {
                if (seat != sit.me && sit.need[seat] > 0
                        && !(respectVoids && sit.isVoid[seat][c / 13])) {
                    count++;
                }
            }
            options[idx] = count;
            idx++;
        }

        // Shuffle, then deal the most constrained cards first.
        for (int i = n - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = cards[i]; cards[i] = cards[j]; cards[j] = t;
            t = options[i]; options[i] = options[j]; options[j] = t;
        }
        int[] order = new int[n];
        int pos = 0;
        for (int want = 0; want <= 3; want++) {
            for (int i = 0; i < n; i++) {
                if (options[i] == want) {
                    order[pos++] = cards[i];
                }
            }
        }

        for (int i = 0; i < n; i++) {
            int c = order[i];
            int weight = 0;
            for (int seat = 0; seat < 4; seat++) {
                if (seat != sit.me && room[seat] > 0
                        && !(respectVoids && sit.isVoid[seat][c / 13])) {
                    weight += room[seat];
                }
            }
            if (weight == 0) {
                return null;
            }
            int pick = random.nextInt(weight);
            for (int seat = 0; seat < 4; seat++) {
                if (seat != sit.me && room[seat] > 0
                        && !(respectVoids && sit.isVoid[seat][c / 13])) {
                    pick -= room[seat];
                    if (pick < 0) {
                        hands[seat] |= 1L << c;
                        room[seat]--;
                        break;
                    }
                }
            }
        }
        return hands;
    }

    /**
     * Plays out the rest of the hand from this deal, with us playing
     * myCard now. Returns our points minus the average of the others'
     * (lower is better), counting shooting the moon.
     */
    private double rollout(long[] world, Situation sit, int myCard) {
        long[] hands = world.clone();
        int[] pts = sit.points.clone();
        int[] trick = new int[4];
        System.arraycopy(sit.trick, 0, trick, 0, sit.trickLength);
        int len = sit.trickLength;
        int lead = sit.leader;

        hands[sit.me] &= ~(1L << myCard);
        trick[len++] = myCard;

        while (true) {
            while (len < 4) {
                int seat = (lead + len) % 4;
                int c = policy(hands, seat, trick, len);
                hands[seat] &= ~(1L << c);
                trick[len++] = c;
            }
            int leadSuit = trick[0] / 13;
            int best = 0;
            for (int i = 1; i < 4; i++) {
                if (trick[i] / 13 == leadSuit && trick[i] > trick[best]) {
                    best = i;
                }
            }
            int winner = (lead + best) % 4;
            pts[winner] += trickPoints(trick);
            lead = winner;
            len = 0;
            if (hands[lead] == 0) {
                break;
            }
        }

        for (int seat = 0; seat < 4; seat++) {
            if (pts[seat] == 26) {
                for (int i = 0; i < 4; i++) {
                    pts[i] = 26;
                }
                pts[seat] = 0;
                break;
            }
        }
        int others = 0;
        for (int seat = 0; seat < 4; seat++) {
            if (seat != sit.me) {
                others += pts[seat];
            }
        }
        return pts[sit.me] - others / 3.0;
    }

    /**
     * A quick, reasonable move for any seat, used inside simulations. Always
     * legal under the follow-suit and two-of-clubs rules.
     */
    private int policy(long[] hands, int seat, int[] trick, int len) {
        long hand = hands[seat];
        boolean holdsQueen = (hand >> QUEEN_OF_SPADES & 1L) != 0;

        if (len == 0) {
            if ((hand & 1L) != 0) {
                return TWO_OF_CLUBS;
            }
            // Lead our lowest card, but don't lead spades into our own queen.
            int bestCard = -1;
            int bestRank = Integer.MAX_VALUE;
            for (int suit = 0; suit < 4; suit++) {
                long m = hand & SUIT_MASK[suit];
                if (m == 0) {
                    continue;
                }
                int c = Long.numberOfTrailingZeros(m);
                int r = c % 13;
                if (suit == SPADES && holdsQueen) {
                    r += 6;
                }
                if (r < bestRank || (r == bestRank && random.nextBoolean())) {
                    bestRank = r;
                    bestCard = c;
                }
            }
            return bestCard;
        }

        int leadSuit = trick[0] / 13;
        long inSuit = hand & SUIT_MASK[leadSuit];
        if (inSuit != 0) {
            int winning = trick[0];
            for (int i = 1; i < len; i++) {
                if (trick[i] / 13 == leadSuit && trick[i] > winning) {
                    winning = trick[i];
                }
            }
            long below = inSuit & ((1L << winning) - 1);
            if (below != 0) {
                return highest(below); // duck as high as we safely can
            }
            long notQueen = inSuit & ~(1L << QUEEN_OF_SPADES);
            if (len == 3) {
                // We win anyway; get rid of our highest card (not the queen).
                return notQueen != 0 ? highest(notQueen) : QUEEN_OF_SPADES;
            }
            int low = Long.numberOfTrailingZeros(inSuit);
            if (low == QUEEN_OF_SPADES && notQueen != 0) {
                return highest(notQueen);
            }
            return low;
        }

        // Can't follow suit: dump the worst card we have.
        if (holdsQueen) {
            return QUEEN_OF_SPADES;
        }
        long everyone = hands[0] | hands[1] | hands[2] | hands[3];
        if ((everyone >> QUEEN_OF_SPADES & 1L) != 0) {
            if ((hand >> ACE_OF_SPADES & 1L) != 0) {
                return ACE_OF_SPADES;
            }
            if ((hand >> KING_OF_SPADES & 1L) != 0) {
                return KING_OF_SPADES;
            }
        }
        long hearts = hand & SUIT_MASK[HEARTS];
        if (hearts != 0) {
            return highest(hearts);
        }
        int bestCard = -1;
        for (long m = hand; m != 0; m &= m - 1) {
            int c = Long.numberOfTrailingZeros(m);
            if (bestCard == -1 || c % 13 > bestCard % 13) {
                bestCard = c;
            }
        }
        return bestCard;
    }

    /** Fallback when search isn't possible: apply the policy to the real state. */
    private Card heuristicChoice(GameState s, List<Card> hand, List<Card> legal) {
        List<Card> current = s.currentTrick();
        int me = (s.getLeaderIndex() + current.size()) % 4;
        long[] hands = new long[4];
        hands[me] = maskOf(hand);
        long played = 0;
        for (List<Card> t : s.previousTricks()) {
            played |= maskOf(t);
        }
        played |= maskOf(current);
        // Put all unseen cards in one other seat so the policy knows
        // whether the queen is still out.
        hands[(me + 1) % 4] = ALL_CARDS & ~played & ~hands[me];
        int[] trick = new int[4];
        for (int i = 0; i < current.size(); i++) {
            trick[i] = index(current.get(i));
        }
        int c = policy(hands, me, trick, current.size());
        for (Card card : legal) {
            if (index(card) == c) {
                return card;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static int index(Card c) {
        return c.getSuit().ordinal() * 13 + (c.getRank() - 2);
    }

    private static long maskOf(List<Card> cards) {
        long m = 0;
        for (Card c : cards) {
            m |= 1L << index(c);
        }
        return m;
    }

    private static int highest(long mask) {
        return 63 - Long.numberOfLeadingZeros(mask);
    }

    private static int trickPoints(int[] trick) {
        int p = 0;
        for (int c : trick) {
            if (c / 13 == HEARTS) {
                p++;
            } else if (c == QUEEN_OF_SPADES) {
                p += 13;
            }
        }
        return p;
    }
}
