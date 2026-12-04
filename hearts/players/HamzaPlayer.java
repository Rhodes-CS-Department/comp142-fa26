package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;

/**
 * High-speed, card-counting Hearts AI using 64-bit bitmask state tracking,
 * holistic 3-card pass optimization, opponent void inference, position-aware
 * ducking/cashing, and moon-shot offense/defense.
 */
public class HamzaPlayer implements Player {

    private static final long ALL_CARDS_MASK = (1L << 52) - 1L;
    private static final int SUIT_MASK_13 = 0x1FFF;

    private static final Card QUEEN_OF_SPADES = new Card(12, Suit.SPADES);
    private static final Card KING_OF_SPADES = new Card(13, Suit.SPADES);
    private static final Card ACE_OF_SPADES = new Card(14, Suit.SPADES);

    public HamzaPlayer() {
    }

    @Override
    public boolean isHuman() {
        return false;
    }

    // =========================================================================
    // 1. HOLISTIC COMBINATORIAL PASSING (Evaluates all 286 3-card combinations)
    // =========================================================================

    @Override
    public Card[] pass(GameState s, List<Card> hand) {
        int n = hand.size();
        if (n < 3) {
            return new Card[0];
        }

        long fullMask = toMask(hand);
        boolean tryMoon = shouldAttemptMoonPass(fullMask);

        int bestI = 0, bestJ = 1, bestK = 2;
        int bestScore = Integer.MIN_VALUE;

        for (int i = 0; i < n - 2; i++) {
            long bitI = cardBit(hand.get(i));
            for (int j = i + 1; j < n - 1; j++) {
                long bitIJ = bitI | cardBit(hand.get(j));
                for (int k = j + 1; k < n; k++) {
                    long passMask = bitIJ | cardBit(hand.get(k));
                    long keptMask = fullMask & ~passMask;
                    int score = tryMoon
                            ? evaluateMoonKeptHand(keptMask)
                            : evaluateDefensiveKeptHand(keptMask);

                    if (score > bestScore) {
                        bestScore = score;
                        bestI = i;
                        bestJ = j;
                        bestK = k;
                    }
                }
            }
        }

        return new Card[]{hand.get(bestI), hand.get(bestJ), hand.get(bestK)};
    }

    /**
     * Checks if a starting 13-card hand is strong enough to shoot the moon.
     */
    private boolean shouldAttemptMoonPass(long fullMask) {
        int spades = (int) ((fullMask >>> 26) & SUIT_MASK_13);
        int hearts = (int) ((fullMask >>> 39) & SUIT_MASK_13);

        // Must hold A, K, Q of Spades and A, K of Hearts
        boolean hasTopSpades = (spades & ((1 << 12) | (1 << 11) | (1 << 10))) == ((1 << 12) | (1 << 11) | (1 << 10));
        boolean hasTopHearts = (hearts & ((1 << 12) | (1 << 11))) == ((1 << 12) | (1 << 11));
        if (!hasTopSpades || !hasTopHearts) {
            return false;
        }

        int highControls = 0;
        for (int s = 0; s < 4; s++) {
            int suitBits = (int) ((fullMask >>> (s * 13)) & SUIT_MASK_13);
            // Count J, Q, K, A (bits 9..12)
            highControls += Integer.bitCount(suitBits & (0xF << 9));
        }
        return highControls >= 10;
    }

    private int evaluateMoonKeptHand(long keptMask) {
        int score = 0;
        for (int s = 0; s < 4; s++) {
            int suitBits = (int) ((keptMask >>> (s * 13)) & SUIT_MASK_13);
            for (int r = 0; r < 13; r++) {
                if ((suitBits & (1 << r)) != 0) {
                    score += (r + 2) * 15;
                }
            }
        }
        return score;
    }

    /**
     * Evaluates the resulting 10-card hand after passing 3 cards.
     * Prioritizes full voids in Clubs/Diamonds (exploiting Trick-1 dumping),
     * spade buffer safety, and shedding high Hearts/unprotected winners.
     */
    private int evaluateDefensiveKeptHand(long keptMask) {
        int clubs = (int) (keptMask & SUIT_MASK_13);
        int diamonds = (int) ((keptMask >>> 13) & SUIT_MASK_13);
        int spades = (int) ((keptMask >>> 26) & SUIT_MASK_13);
        int hearts = (int) ((keptMask >>> 39) & SUIT_MASK_13);

        int score = 0;

        // 1. Side suits (Clubs & Diamonds): void creation & high-card protection
        score += evaluateSideSuit(clubs);
        score += evaluateSideSuit(diamonds);

        // 2. Spades: QS/AS/KS safety depends on how many low spade buffers we keep
        int lowSpades = Integer.bitCount(spades & 0x3FF); // ranks 2..J
        boolean hasQS = (spades & (1 << 10)) != 0;
        boolean hasKS = (spades & (1 << 11)) != 0;
        boolean hasAS = (spades & (1 << 12)) != 0;

        if (hasQS) {
            if (lowSpades >= 4) {
                score -= 35;
            } else if (lowSpades == 3) {
                score -= 140;
            } else {
                score -= 500;
            }
        }
        if (hasAS) {
            if (lowSpades >= 3) {
                score -= 30;
            } else if (lowSpades == 2) {
                score -= 160;
            } else {
                score -= 340;
            }
        }
        if (hasKS) {
            if (lowSpades >= 3) {
                score -= 20;
            } else if (lowSpades == 2) {
                score -= 130;
            } else {
                score -= 300;
            }
        }

        // 3. Hearts: penalize high hearts, reward keeping low ducking hearts
        int lowHearts = Integer.bitCount(hearts & 0x1F); // ranks 2..6
        score += lowHearts * 16;

        for (int r = 5; r < 13; r++) { // ranks 7..A
            if ((hearts & (1 << r)) != 0) {
                int rank = r + 2;
                score -= (rank - 5) * 20;
            }
        }

        return score;
    }

    private int evaluateSideSuit(int suitBits) {
        int count = Integer.bitCount(suitBits);
        if (count == 0) {
            // Full void: lets us immediately dump QS or Hearts on the first lead of this suit
            return 190;
        }

        int score = 0;
        if (count == 1) {
            score += 80;
        } else if (count == 2) {
            score += 35;
        }

        int lowBuffers = Integer.bitCount(suitBits & 0x3F); // ranks 2..7
        if ((suitBits & (1 << 12)) != 0) { // Ace
            score -= (lowBuffers >= 2) ? 20 : 75;
        }
        if ((suitBits & (1 << 11)) != 0) { // King
            score -= (lowBuffers >= 2) ? 15 : 60;
        }
        if ((suitBits & (1 << 10)) != 0) { // Queen
            score -= (lowBuffers >= 1) ? 10 : 45;
        }
        if ((suitBits & (1 << 9)) != 0) { // Jack
            score -= (lowBuffers >= 1) ? 5 : 25;
        }
        return score;
    }

    // =========================================================================
    // 2. SNIPER CARD PLAY (Bitmask Tracking + Void Inference + Moon Logic)
    // =========================================================================

    @Override
    public Card play(GameState s, List<Card> hand) {
        List<Card> legalMoves = new ArrayList<>(hand.size());
        for (Card c : hand) {
            if (Rules.playValid(s, hand, c)) {
                legalMoves.add(c);
            }
        }
        if (legalMoves.size() == 1) {
            return legalMoves.get(0);
        }

        BoardIntel intel = analyzeState(s, hand);
        Card choice;

        if (intel.offensiveMoon) {
            choice = chooseOffensiveMoonPlay(s, legalMoves, intel);
        } else if (s.currentTrick().isEmpty()) {
            choice = chooseLead(legalMoves, hand, intel);
        } else if (legalMoves.get(0).getSuit() == s.getLeadingSuit()) {
            choice = chooseFollow(s, legalMoves, intel);
        } else {
            choice = chooseSlough(s, legalMoves, hand, intel);
        }

        // 100% legal fallback guarantee
        if (choice == null || !Rules.playValid(s, hand, choice)) {
            return legalMoves.get(0);
        }
        return choice;
    }

    /**
     * Chooses the safest lead card using unseen card counts, QS status,
     * and inferred opponent voids.
     */
    private Card chooseLead(List<Card> legalMoves, List<Card> hand, BoardIntel intel) {
        Card best = legalMoves.get(0);
        int lowestRisk = Integer.MAX_VALUE;

        for (Card c : legalMoves) {
            Suit suit = c.getSuit();
            int rank = c.getRank();
            int lowerUnseen = countLowerUnseen(c, intel.unseenMask);
            int higherUnseen = countHigherUnseen(c, intel.unseenMask);
            int totalUnseenInSuit = countSuitUnseen(suit, intel.unseenMask);
            int voidOpponents = countVoidOpponents(suit, intel);

            int risk = rank * 10;

            // Never lead QS, or AS/KS while QS is still out
            if (c.equals(QUEEN_OF_SPADES)) {
                risk += 5000;
            } else if ((c.equals(ACE_OF_SPADES) || c.equals(KING_OF_SPADES)) && intel.queenOut) {
                risk += 2500;
            } else if (suit == Suit.SPADES && rank < 12 && intel.queenOut) {
                // Leading a low spade while QS is out safely flushes QS
                risk -= 85;
            }

            // Avoid leading Hearts unless it's a guaranteed low exit
            if (suit == Suit.HEARTS) {
                risk += 180 + rank * 14;
            }

            // Penalize leading suits where opponents are already proven void (they will slough points)
            risk += voidOpponents * 140;

            // Guaranteed duck if no unseen cards in this suit are lower than ours
            if (lowerUnseen == 0 && totalUnseenInSuit > 0) {
                risk -= 75;
            }

            // Prefer suits with many higher cards still held by opponents
            risk -= higherUnseen * 12;

            // Moon-shot defense: if an opponent is threatening a sweep, probe with a high card
            // in a suit where they still have cards so we can capture 1 point and break their run
            if (intel.moonShooter != -1) {
                boolean shooterVoid = (intel.voidMask[intel.moonShooter] & (1 << suit.ordinal())) != 0;
                if (!shooterVoid && higherUnseen == 0 && !c.equals(QUEEN_OF_SPADES)) {
                    risk -= 220;
                }
            }

            if (risk < lowestRisk) {
                lowestRisk = risk;
                best = c;
            }
        }

        return best;
    }

    /**
     * Chooses the optimal card when following the leading suit.
     */
    private Card chooseFollow(GameState s, List<Card> legalMoves, BoardIntel intel) {
        List<Card> trick = s.currentTrick();
        Suit leadSuit = s.getLeadingSuit();
        int highestInTrick = highestRankOfSuit(trick, leadSuit);
        int pointsInTrick = Rules.trickPoint(trick);
        boolean isLastPlayer = (trick.size() == 3);

        List<Card> under = new ArrayList<>(legalMoves.size());
        List<Card> over = new ArrayList<>(legalMoves.size());
        for (Card c : legalMoves) {
            if (c.getRank() < highestInTrick) {
                under.add(c);
            } else {
                over.add(c);
            }
        }

        // 1. Moon-shot defense: stop a sweep if points are on the table
        if (intel.moonShooter != -1 && pointsInTrick > 0 && !over.isEmpty()) {
            return isLastPlayer ? lowestRankCard(over) : highestRankCard(over);
        }

        // 2. If we can duck below the current trick leader, play our HIGHEST safe duck
        if (!under.isEmpty()) {
            // If KS or AS was already played in this trick, dump QS safely right under it!
            if (leadSuit == Suit.SPADES && under.contains(QUEEN_OF_SPADES)) {
                return QUEEN_OF_SPADES;
            }
            return highestRankCard(under);
        }

        // 3. All our legal cards beat the current trick leader
        if (isLastPlayer) {
            // Last to act: we win regardless, so shed our highest card (protecting QS if possible)
            return highestNonQueenSpade(over);
        }

        // 4. Not last to act: check if players behind us could dump points or QS
        boolean queenDanger = (leadSuit == Suit.SPADES) && intel.queenOut && !trick.contains(QUEEN_OF_SPADES);
        boolean followerBehindVoid = hasVoidFollowerBehind(s, leadSuit, intel);

        if (pointsInTrick > 0 || queenDanger || followerBehindVoid) {
            return lowestNonQueenSpade(over);
        }

        // 5. On a 0-point early trick in Clubs/Diamonds with >= 9 unseen cards and no known voids,
        // shed an Ace/King now while it is safe rather than getting stuck with it late
        int unseenInSuit = countSuitUnseen(leadSuit, intel.unseenMask);
        if (unseenInSuit >= 9 && (leadSuit == Suit.CLUBS || leadSuit == Suit.DIAMONDS)) {
            return highestRankCard(over);
        }

        return lowestNonQueenSpade(over);
    }

    /**
     * Chooses the highest-danger card to discard when void in the leading suit.
     */
    private Card chooseSlough(GameState s, List<Card> legalMoves, List<Card> hand, BoardIntel intel) {
        List<Card> trick = s.currentTrick();
        int winnerOffset = currentTrickWinnerOffset(trick);
        int currentWinnerSeat = (s.getLeaderIndex() + winnerOffset) % 4;
        boolean shooterWinning = (intel.moonShooter != -1 && currentWinnerSeat == intel.moonShooter);

        Card bestDiscard = legalMoves.get(0);
        int highestDanger = Integer.MIN_VALUE;

        for (Card c : legalMoves) {
            Suit suit = c.getSuit();
            int rank = c.getRank();
            int danger;

            if (c.equals(QUEEN_OF_SPADES)) {
                danger = shooterWinning ? -10000 : 10000;
            } else if ((c.equals(ACE_OF_SPADES) || c.equals(KING_OF_SPADES)) && intel.queenOut) {
                danger = 8500 + rank * 10;
            } else if (suit == Suit.HEARTS) {
                danger = shooterWinning ? (-5000 - rank * 10) : (5500 + rank * 40);
            } else {
                // High side-suit cards without low buffers are very dangerous
                int lowerInHand = countLowerInHand(c, hand);
                danger = 1000 + rank * 35 - lowerInHand * 90;

                // Bonus if discarding this card creates a brand-new void in that suit
                if (countSuitInHand(hand, suit) == 1) {
                    danger += 650;
                }
            }

            if (danger > highestDanger) {
                highestDanger = danger;
                bestDiscard = c;
            }
        }

        return bestDiscard;
    }

    /**
     * Offensive play when actively sweeping all 26 points.
     */
    private Card chooseOffensiveMoonPlay(GameState s, List<Card> legalMoves, BoardIntel intel) {
        if (s.currentTrick().isEmpty()) {
            // Lead guaranteed top winners first
            for (Card c : legalMoves) {
                if (countHigherUnseen(c, intel.unseenMask) == 0) {
                    return c;
                }
            }
            return highestRankCard(legalMoves);
        }

        Suit leadSuit = s.getLeadingSuit();
        if (legalMoves.get(0).getSuit() == leadSuit) {
            int highestInTrick = highestRankOfSuit(s.currentTrick(), leadSuit);
            Card bestWin = null;
            for (Card c : legalMoves) {
                if (c.getRank() > highestInTrick) {
                    if (bestWin == null || c.getRank() > bestWin.getRank()) {
                        bestWin = c;
                    }
                }
            }
            return (bestWin != null) ? bestWin : lowestRankCard(legalMoves);
        }

        // Void: discard lowest non-point card to preserve winners
        Card bestDiscard = legalMoves.get(0);
        int lowestKeepValue = Integer.MAX_VALUE;
        for (Card c : legalMoves) {
            int val = c.getRank() + (c.getSuit() == Suit.HEARTS ? 50 : 0)
                    + (c.equals(QUEEN_OF_SPADES) ? 100 : 0);
            if (val < lowestKeepValue) {
                lowestKeepValue = val;
                bestDiscard = c;
            }
        }
        return bestDiscard;
    }

    // =========================================================================
    // 3. BITWISE STATE RECONSTRUCTION & HELPERS
    // =========================================================================

    private static class BoardIntel {
        long unseenMask;
        boolean queenOut;
        int moonShooter;
        boolean offensiveMoon;
        int[] voidMask = new int[4];
    }

    private BoardIntel analyzeState(GameState s, List<Card> hand) {
        BoardIntel intel = new BoardIntel();
        long myMask = toMask(hand);
        long playedMask = 0L;

        List<List<Card>> prev = s.previousTricks();
        List<Card> curr = s.currentTrick();
        int mySeat = (s.getLeaderIndex() + curr.size()) % 4;

        // Reconstruct seat points and opponent voids backwards from current leader
        int[] seatPoints = new int[4];
        int nextLeader = s.getLeaderIndex();

        for (int t = prev.size() - 1; t >= 0; t--) {
            List<Card> trick = prev.get(t);
            if (trick.size() == 4) {
                int winnerOffset = Rules.trickWinner(trick);
                int winnerSeat = nextLeader;
                int trickLeader = (winnerSeat - winnerOffset + 4) % 4;

                seatPoints[winnerSeat] += Rules.trickPoint(trick);
                Suit ledSuit = trick.get(0).getSuit();

                for (int i = 0; i < 4; i++) {
                    Card c = trick.get(i);
                    playedMask |= cardBit(c);
                    if (c.getSuit() != ledSuit) {
                        int seat = (trickLeader + i) % 4;
                        intel.voidMask[seat] |= (1 << ledSuit.ordinal());
                    }
                }
                nextLeader = trickLeader;
            }
        }

        // Include current trick cards and void info
        if (!curr.isEmpty()) {
            Suit ledSuit = curr.get(0).getSuit();
            for (int i = 0; i < curr.size(); i++) {
                Card c = curr.get(i);
                playedMask |= cardBit(c);
                if (i > 0 && c.getSuit() != ledSuit) {
                    int seat = (s.getLeaderIndex() + i) % 4;
                    intel.voidMask[seat] |= (1 << ledSuit.ordinal());
                }
            }
        }

        intel.unseenMask = ALL_CARDS_MASK & ~(playedMask | myMask);
        long qsBit = cardBit(QUEEN_OF_SPADES);
        intel.queenOut = (intel.unseenMask & qsBit) != 0;

        // Detect defensive or offensive moon-shot states
        int pointHolders = 0;
        int soleHolder = -1;
        for (int seat = 0; seat < 4; seat++) {
            if (seatPoints[seat] > 0) {
                pointHolders++;
                soleHolder = seat;
            }
        }

        intel.moonShooter = -1;
        intel.offensiveMoon = false;
        if (pointHolders == 1) {
            if (soleHolder != mySeat && seatPoints[soleHolder] >= 14) {
                intel.moonShooter = soleHolder;
            } else if (soleHolder == mySeat && seatPoints[mySeat] >= 16) {
                int guaranteedWinners = 0;
                for (Card c : hand) {
                    if (countHigherUnseen(c, intel.unseenMask) == 0) {
                        guaranteedWinners++;
                    }
                }
                if (guaranteedWinners * 2 >= hand.size()) {
                    intel.offensiveMoon = true;
                }
            }
        }

        return intel;
    }

    private long toMask(List<Card> cards) {
        long mask = 0L;
        for (Card c : cards) {
            mask |= cardBit(c);
        }
        return mask;
    }

    private long cardBit(Card c) {
        return 1L << (c.getSuit().ordinal() * 13 + (c.getRank() - 2));
    }

    private int countLowerUnseen(Card target, long unseenMask) {
        int count = target.getRank() - 2;
        if (count <= 0) {
            return 0;
        }
        int base = target.getSuit().ordinal() * 13;
        long lowerMask = ((1L << count) - 1L) << base;
        return Long.bitCount(unseenMask & lowerMask);
    }

    private int countHigherUnseen(Card target, long unseenMask) {
        int count = 14 - target.getRank();
        if (count <= 0) {
            return 0;
        }
        int start = target.getSuit().ordinal() * 13 + (target.getRank() - 1);
        long higherMask = ((1L << count) - 1L) << start;
        return Long.bitCount(unseenMask & higherMask);
    }

    private int countSuitUnseen(Suit suit, long unseenMask) {
        long suitMask = ((long) SUIT_MASK_13) << (suit.ordinal() * 13);
        return Long.bitCount(unseenMask & suitMask);
    }

    private int countVoidOpponents(Suit suit, BoardIntel intel) {
        int bit = 1 << suit.ordinal();
        int count = 0;
        for (int seat = 0; seat < 4; seat++) {
            if ((intel.voidMask[seat] & bit) != 0) {
                count++;
            }
        }
        return count;
    }

    private boolean hasVoidFollowerBehind(GameState s, Suit leadSuit, BoardIntel intel) {
        int playedCount = s.currentTrick().size();
        int bit = 1 << leadSuit.ordinal();
        for (int offset = playedCount + 1; offset < 4; offset++) {
            int seat = (s.getLeaderIndex() + offset) % 4;
            if ((intel.voidMask[seat] & bit) != 0) {
                return true;
            }
        }
        return false;
    }

    private int currentTrickWinnerOffset(List<Card> trick) {
        Suit leadSuit = trick.get(0).getSuit();
        int maxRank = -1;
        int winOffset = 0;
        for (int i = 0; i < trick.size(); i++) {
            Card c = trick.get(i);
            if (c.getSuit() == leadSuit && c.getRank() > maxRank) {
                maxRank = c.getRank();
                winOffset = i;
            }
        }
        return winOffset;
    }

    private int highestRankOfSuit(List<Card> cards, Suit suit) {
        int max = -1;
        for (Card c : cards) {
            if (c.getSuit() == suit && c.getRank() > max) {
                max = c.getRank();
            }
        }
        return max;
    }

    private int countSuitInHand(List<Card> hand, Suit suit) {
        int count = 0;
        for (Card c : hand) {
            if (c.getSuit() == suit) {
                count++;
            }
        }
        return count;
    }

    private int countLowerInHand(Card target, List<Card> hand) {
        int count = 0;
        for (Card c : hand) {
            if (c.getSuit() == target.getSuit() && c.getRank() < target.getRank()) {
                count++;
            }
        }
        return count;
    }

    private Card lowestRankCard(List<Card> cards) {
        Card lowest = cards.get(0);
        for (Card c : cards) {
            if (c.getRank() < lowest.getRank()) {
                lowest = c;
            }
        }
        return lowest;
    }

    private Card highestRankCard(List<Card> cards) {
        Card highest = cards.get(0);
        for (Card c : cards) {
            if (c.getRank() > highest.getRank()) {
                highest = c;
            }
        }
        return highest;
    }

    private Card highestNonQueenSpade(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!c.equals(QUEEN_OF_SPADES) && (best == null || c.getRank() > best.getRank())) {
                best = c;
            }
        }
        return (best != null) ? best : cards.get(0);
    }

    private Card lowestNonQueenSpade(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!c.equals(QUEEN_OF_SPADES) && (best == null || c.getRank() < best.getRank())) {
                best = c;
            }
        }
        return (best != null) ? best : cards.get(0);
    }
}