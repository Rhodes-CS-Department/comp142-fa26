package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;

/**
HeartsBreaker - a player who breaks hearts (and spades) with a few tricks up its sleeve.
The class is split in two parts:

PART 1 - Resposible for
PART 2 - written with AI help
*/
public class HeartsBreaker implements Player {

    private static final int QUEEN = 12;
    private static final int KING = 13;
    private static final int ACE = 14;

    private List<Card> hand;

    public HeartsBreaker() {
    }

    // PART 1 

    public boolean isHuman() {
        return false;
    }

    /*
    Chooses a card to play. 
    Only legal cards are chosen
    */
    public Card play(GameState s, List<Card> hand) {
        this.hand = hand;
        List<Card> legal = legalCards(s, hand);
        if (legal.size() == 1) {
            return legal.get(0);            
        }

        remember(s);    // PART 2                    

        List<Card> trick = s.currentTrick();
        if (trick.isEmpty()) {
            return chooseLead(legal);     
        }
        if (legal.get(0).getSuit() == s.getLeadingSuit()) {
            return chooseFollow(legal, trick, s.getLeaderIndex()); 
        }
        return chooseDiscard(legal, trick, s.getLeaderIndex());    
    }

    /*
    Chooses 3 cards to pass. 
    Every card gets a "danger" score and passes the 3 most dangerous ones.
    */
    public Card[] pass(GameState s, List<Card> hand) {
        int[] danger = new int[hand.size()];
        for (int i = 0; i < hand.size(); i++) {
            danger[i] = dangerScore(hand.get(i), hand);
        }
        return pickMostDangerous(hand, danger);
    }

    // we record every legal card instead of returning the first one.

    private List<Card> legalCards(GameState s, List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (int i = 0; i < hand.size(); i++) {
            if (Rules.playValid(s, hand, hand.get(i))) {
                legal.add(hand.get(i));
            }
        }
        return legal;
    }

    // Passing

    // How dangerous a card is to keep. Higher = pass it away.
    private int dangerScore(Card c, List<Card> hand) {
        if (lowHeartKeeper(c)) {
            return -100;                    // never pass these
        }
        if (queenGuard(c, hand)) {
            if (c.getRank() == QUEEN) {
                return 100;                 // the Queen is the worst card
            }
            return 90;                      // the King or Ace of spades
        }
        if (c.getSuit() == Suit.HEARTS && c.getRank() >= 10) {
            return c.getRank() + 10;        // high hearts win point tricks
        }
        if (voidMaker(c, hand)) {
            return c.getRank() + 50;
        }
        return c.getRank();                 // else higher = riskier
    }

    /*
    Queen guard: the Q, K and A of spades are dangerous unless we hold
    4+ lower spades to play under the Queen when spades are led.
    Returns true if this card should be passed for that reason.
    */
    private boolean queenGuard(Card c, List<Card> hand) {
        if (c.getSuit() != Suit.SPADES || c.getRank() < QUEEN) {
            return false;
        }
        int lowSpades = 0;
        for (Card x : hand) {
            if (x.getSuit() == Suit.SPADES && x.getRank() < QUEEN) {
                lowSpades++;
            }
        }
        return lowSpades < 4;
    }

    /*
    Low heart keeper: the 2, 3 and 4 of hearts almost never win a trick. 
    Keeping them lets us lose heart tricks on purpose, 
    and they help stop someone shooting the moon.
    */
    private boolean lowHeartKeeper(Card c) {
        return c.getSuit() == Suit.HEARTS && c.getRank() <= 4;
    }

    /*
    Void maker: if we hold only 1 or 2 clubs or diamonds, passing them leaves us with none. 
    Then, whenever that suit is led, we can throw away dangerous cards instead.
    */
    private boolean voidMaker(Card c, List<Card> hand) {
        boolean sideSuit = c.getSuit() == Suit.CLUBS
                || c.getSuit() == Suit.DIAMONDS;
        return sideSuit && countSuit(hand, c.getSuit()) <= 2;
    }

    // Picks the 3 cards with the highest danger scores. 
    private Card[] pickMostDangerous(List<Card> hand, int[] danger) {
        Card[] result = new Card[3];
        boolean[] picked = new boolean[hand.size()];
        for (int k = 0; k < 3; k++) {
            int best = -1;
            for (int i = 0; i < hand.size(); i++) {
                if (!picked[i] && (best == -1 || danger[i] > danger[best])) {
                    best = i;
                }
            }
            picked[best] = true;
            result[k] = hand.get(best);
        }
        return result;
    }

    // Leading (we play first)

    /*
    Leads the legal card with the lowest danger score (safest). 
    The scores come from safeLead() (Part 2) and queenHunt().
    */
    private Card chooseLead(List<Card> legal) {
        if (iShoot) {
            return moonShooterLead(legal);              // Part 2
        }
        Card best = null;
        int bestScore = 0;
        for (Card c : legal) {
            int score = safeLead(c) + queenHunt(c);
            if (best == null || score < bestScore) {
                best = c;
                bestScore = score;
            } else if (score == bestScore && c.getRank() < best.getRank()) {
                best = c;                               // tie: lower card
            }
        }
        return best;
    }

    /*
    Queen hunt: if we hold no Q, K or A of spades and the Queen is still out, 
    leading low spades is safe for us and forces the Queen out onto someone else. 
    Returns a bonus (negative = better).
    */
    private int queenHunt(Card c) {
        if (c.getSuit() != Suit.SPADES || !queenStillOut()) {
            return 0;
        }
        for (Card x : hand) {
            if (x.getSuit() == Suit.SPADES && x.getRank() >= QUEEN) {
                return 0;                   // we'd risk catching it
            }
        }
        return -5;
    }

    // When Following (we have the led suit)

    // Chooses a card when we have the led suit. 
    private Card chooseFollow(List<Card> legal, List<Card> trick, int leader) {
        int winRank = trick.get(winningPosition(trick)).getRank();
        int points = Rules.trickPoint(trick);
        boolean last = trick.size() == 3;

        if (iShoot) {
            return moonShooterFollow(legal, winRank);   // Part 2
        }
        Card block = moonBlockerFollow(legal, winRank, winnerSeat(trick, leader), points);
        if (block != null) {
            return block;                               // Part 2
        }
        Card free = freeWin(legal, winRank, points, last);
        if (free != null) {
            return free;
        }
        return duck(legal, winRank, last);
    }

    /* 
    Duck: play the highest card that still loses. That gets rid of a  
    fairly high card without winning anything.
    */
    private Card duck(List<Card> legal, int winRank, boolean last) {
        Card bestLoser = null;
        for (Card c : legal) {
            if (c.getRank() < winRank) {
                if (bestLoser == null || c.getRank() > bestLoser.getRank()) {
                    bestLoser = c;
                }
            }
        }
        if (bestLoser != null) {
            return bestLoser;
        }

        // Every card we have would win right now.
        if (last) {
            // We win no matter what, so throw our highest card,
            // but keep the Queen out of a trick we're taking.
            Card top = highestNotQueen(legal);
            if (top != null) {
                return top;
            }
            return highest(legal);
        }
        // Players after us might still beat a low card.
        Card low = lowestNotQueen(legal);
        if (low != null) {
            return low;
        }
        return lowest(legal);
    }

    /*
    Free win: we play last and the trick has no points, so winning it costs nothing. 
    Win with our highest card (not the Queen) to get rid of it safely. 
    */
    private Card freeWin(List<Card> legal, int winRank, int points, boolean last) {
        if (!last || points > 0) {
            return null;
        }
        Card top = highestNotQueen(legal);
        if (top != null && top.getRank() > winRank) {
            return top;
        }
        return null;
    }

    // Discarding (we don't have the led suit)

    // Chooses a card when we can't follow suit. 
    private Card chooseDiscard(List<Card> legal, List<Card> trick, int leader) {
        if (iShoot) {
            return moonShooterDiscard(legal);           // Part 2
        }
        Card block = moonBlockerDiscard(legal, winnerSeat(trick, leader));
        if (block != null) {
            return block;                               // Part 2
        }
        return smartDump(legal);
    }

    /*
    Smart dump: throw away the most dangerous card we can, in order:
    1. the Queen of Spades
    2. the Ace or King of Spades, while the Queen is still out
    3. our highest heart (giving points away beats keeping them)
    4. our highest card that isn't an escape card
    */
    private Card smartDump(List<Card> legal) {
        // 1. The Queen of Spades.
        Card queen = new Card(QUEEN, Suit.SPADES);
        if (legal.contains(queen)) {
            return queen;
        }

        // 2. The Ace or King of Spades.
        if (queenStillOut()) {                          // Part 2
            Card ace = new Card(ACE, Suit.SPADES);
            Card king = new Card(KING, Suit.SPADES);
            if (legal.contains(ace)) {
                return ace;
            }
            if (legal.contains(king)) {
                return king;
            }
        }

        // 3. Our highest heart.
        Card heart = null;
        for (Card c : legal) {
            if (c.getSuit() == Suit.HEARTS) {
                if (heart == null || c.getRank() > heart.getRank()) {
                    heart = c;
                }
            }
        }
        if (heart != null) {
            return heart;
        }

        // 4. Our highest card that isn't an escape card.
        Card best = null;
        for (Card c : legal) {
            if (!escapeCard(c)) {
                if (best == null || betterDump(c, best)) {
                    best = c;
                }
            }
        }
        if (best != null) {
            return best;
        }
        return highest(legal);          // only escape cards left
    }

    /*
    Escape cards: the lowest card we hold in a suit, if it's a 5 or lower, is an "escape card". 
    It lets us lose the lead later when we don't want it, so smartDump tries not to throw it away.
    */
    private boolean escapeCard(Card c) {
        if (c.getRank() > 5) {
            return false;
        }
        for (Card x : hand) {
            if (x.getSuit() == c.getSuit() && x.getRank() < c.getRank()) {
                return false;           // we have a lower one in this suit
            }
        }
        return true;
    }

    /*
    Queen trap: once the Ace and King of Spades are gone, our Queen can't be beaten, so any spade trick we play it in is ours. 
    We stop leading spades (safeLead) and throw the Queen away the first time we can't follow suit (smartDump).
    */
    private boolean queenTrap() {
        boolean haveQueen = hand.contains(new Card(QUEEN, Suit.SPADES));
        boolean aceGone = played(new Card(ACE, Suit.SPADES));
        boolean kingGone = played(new Card(KING, Suit.SPADES));
        return haveQueen && aceGone && kingGone;
    }

    /*
    Used by smartDump: true if c is a better card to throw away than best. 
    Higher rank is better; on a tie, the card from our shorter uit is better.
    */
    private boolean betterDump(Card c, Card best) {
        if (c.getRank() != best.getRank()) {
            return c.getRank() > best.getRank();
        }
        return countSuit(hand, c.getSuit()) < countSuit(hand, best.getSuit());
    }

    // helpers

    // Position in the trick of the card currently winning it
    private int winningPosition(List<Card> trick) {
        Suit led = trick.get(0).getSuit();
        int best = 0;
        for (int i = 1; i < trick.size(); i++) {
            Card c = trick.get(i);
            if (c.getSuit() == led && c.getRank() > trick.get(best).getRank()) {
                best = i;
            }
        }
        return best;
    }

    // The seat number of the player currently winning the trick. 
    private int winnerSeat(List<Card> trick, int leader) {
        return (leader + winningPosition(trick)) % 4;
    }

    // How many cards of a suit are in a list. 
    private int countSuit(List<Card> cards, Suit suit) {
        int count = 0;
        for (Card c : cards) {
            if (c.getSuit() == suit) {
                count++;
            }
        }
        return count;
    }

    // True for the Queen of Spades. 
    private boolean isQueen(Card c) {
        return c.getSuit() == Suit.SPADES && c.getRank() == QUEEN;
    }

    // True for cards worth points: hearts and the Queen of Spades.
    private boolean hasPoints(Card c) {
        return c.getSuit() == Suit.HEARTS || isQueen(c);
    }

    // Highest-ranked card in the list. 
    private Card highest(List<Card> cards) {
        Card best = cards.get(0);
        for (Card c : cards) {
            if (c.getRank() > best.getRank()) {
                best = c;
            }
        }
        return best;
    }

    // Lowest-ranked card in the list. 
    private Card lowest(List<Card> cards) {
        Card best = cards.get(0);
        for (Card c : cards) {
            if (c.getRank() < best.getRank()) {
                best = c;
            }
        }
        return best;
    }

    // Highest card that isn't the Queen of Spades or null. 
    private Card highestNotQueen(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!isQueen(c)) {
                if (best == null || c.getRank() > best.getRank()) {
                    best = c;
                }
            }
        }
        return best;
    }

    // Lowest card that isn't the Queen of Spades or null. 
    private Card lowestNotQueen(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!isQueen(c)) {
                if (best == null || c.getRank() < best.getRank()) {
                    best = c;
                }
            }
        }
        return best;
    }

    // Highest card worth no points or null
    private Card highestNoPoints(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!hasPoints(c)) {
                if (best == null || c.getRank() > best.getRank()) {
                    best = c;
                }
            }
        }
        return best;
    }

    // Lowest card worth no point or nulkl
    private Card lowestNoPoints(List<Card> cards) {
        Card best = null;
        for (Card c : cards) {
            if (!hasPoints(c)) {
                if (best == null || c.getRank() < best.getRank()) {
                    best = c;
                }
            }
        }
        return best;
    }

    // PART 2 - written with AI help 

    // Moon limits. An opponent with MOON_WARNING points (while everyone
    // else has 0) might be shooting the moon. With MOON_ATTEMPT points,
    // we try to shoot the moon ourselves.
    private static final int MOON_WARNING = 10;
    private static final int MOON_ATTEMPT = 20;

    // Our memory of this hand, filled in by remember() every turn.

    // Stores which cards have been played: seen[cardId] is true once
    // that card has been played this hand.
    private boolean[] seen;

    // Stores our seat number, from 0 to 3.
    private int me;

    // Stores how many points each seat has taken this hand:
    // taken[seat] = that player's points.
    private int[] taken;

    // Stores who led each previous trick: trickLeaders[i] = the seat
    // that led trick number i.
    private int[] trickLeaders;

    // Stores which players are out of which suits: voids[seat][suit] is
    // true if that player has no cards of that suit left.
    private boolean[][] voids;

    // Stores the seat of an opponent who might shoot the moon, or -1
    // if nobody is.
    private int shooter;

    // Stores true if we are trying to shoot the moon ourselves.
    private boolean iShoot;

    // Memory tricks

    /** Runs all the memory tricks, then checks for a moon shot. */
    private void remember(GameState s) {
        cardCounter(s);
        seatDetective(s);
        voidTracker(s);
        moonCheck();
    }

    /**
       Card counter: marks every card played so far this hand. A card that
       is not seen and not in our hand must be in an opponent's hand.
    */
    private void cardCounter(GameState s) {
        seen = new boolean[52];
        for (List<Card> oldTrick : s.previousTricks()) {
            for (Card c : oldTrick) {
                seen[cardId(c)] = true;
            }
        }
        for (Card c : s.currentTrick()) {
            seen[cardId(c)] = true;
        }
    }

    /** Gives each of the 52 cards a number from 0 to 51. */
    private int cardId(Card c) {
        return c.getSuit().ordinal() * 13 + (c.getRank() - 2);
    }

    /** True if this card has already been played this hand. */
    private boolean played(Card c) {
        return seen[cardId(c)];
    }

    /**
       Counts cards of a suit, from rank low to rank high, that are still
       out there: not played yet and not in our hand.
    */
    private int unseen(Suit suit, int low, int high) {
        int count = 0;
        for (int rank = low; rank <= high; rank++) {
            Card c = new Card(rank, suit);
            if (!seen[cardId(c)] && !hand.contains(c)) {
                count++;
            }
        }
        return count;
    }

    /** True if the Queen of Spades is in an opponent's hand. */
    private boolean queenStillOut() {
        return unseen(Suit.SPADES, QUEEN, QUEEN) == 1;
    }

    /**
       Seat detective: GameState never says who won old tricks, but the
       winner of each trick leads the next one. Starting from the current
       leader and walking backwards, we find who led and who won every
       trick, and add up each player's points.
    */
    private void seatDetective(GameState s) {
        // Our seat: the leader, plus the number of players before us.
        me = (s.getLeaderIndex() + s.currentTrick().size()) % 4;

        List<List<Card>> old = s.previousTricks();
        taken = new int[4];
        trickLeaders = new int[old.size()];

        int winner = s.getLeaderIndex();    // won the most recent trick
        for (int i = old.size() - 1; i >= 0; i--) {
            List<Card> t = old.get(i);
            taken[winner] += Rules.trickPoint(t);
            // Whoever led trick i is the winner, minus the winning position.
            trickLeaders[i] = (winner - Rules.trickWinner(t) + 4) % 4;
            winner = trickLeaders[i];       // ...and they won trick i - 1
        }
    }

    /**
       Void tracker: a player who doesn't follow the led suit has none of
       it left. We remember that so we don't lead that suit, because
       they'd throw hearts or the Queen onto our trick.
    */
    private void voidTracker(GameState s) {
        voids = new boolean[4][4];
        List<List<Card>> old = s.previousTricks();
        for (int i = 0; i < old.size(); i++) {
            markVoids(old.get(i), trickLeaders[i]);
        }
        markVoids(s.currentTrick(), s.getLeaderIndex());
    }

    /** Marks every player in this trick who didn't follow suit. */
    private void markVoids(List<Card> trick, int leader) {
        if (trick.isEmpty()) {
            return;
        }
        Suit led = trick.get(0).getSuit();
        for (int i = 1; i < trick.size(); i++) {
            if (trick.get(i).getSuit() != led) {
                voids[(leader + i) % 4][led.ordinal()] = true;
            }
        }
    }

    // Lead scoring

    /**
       Safe lead: scores how risky it is to lead this card. Lower is safer.
    */
    private int safeLead(Card c) {
        Suit suit = c.getSuit();

        // Unseen cards lower than ours could fall under it and make us
        // win. The fewer there are, the safer the card.
        int score = unseen(suit, 2, c.getRank() - 1);

        // Almost none of this suit left out there: opponents are probably
        // out of it and will dump points on us.
        if (unseen(suit, 2, ACE) <= 2) {
            score += 20;
        }
        // Void tracker: each opponent we KNOW is out of this suit could
        // dump hearts or the Queen on us.
        for (int p = 0; p < 4; p++) {
            if (p != me && voids[p][suit.ordinal()]) {
                score += 15;
            }
        }
        // Spade dangers.
        if (suit == Suit.SPADES) {
            if (c.getRank() == QUEEN) {
                score += 100;               // never lead the Queen
            } else if (c.getRank() > QUEEN && queenStillOut()) {
                score += 40;                // K/A could catch the Queen
            }
            if (queenTrap()) {
                score += 30;                // keep spades as cover
            }
        }
        return score;
    }

    // Moon strategy
    // Taking all 26 points gives everyone ELSE 26 points instead.

    /**
       Uses the seat detective's point totals to spot a moon shot.
       shooter = an opponent who has every point so far (10 or more).
       iShoot  = we have every point so far (20 or more).
    */
    private void moonCheck() {
        int total = taken[0] + taken[1] + taken[2] + taken[3];
        shooter = -1;
        for (int p = 0; p < 4; p++) {
            if (p != me && taken[p] == total && total >= MOON_WARNING) {
                shooter = p;
            }
        }
        iShoot = taken[me] == total && total >= MOON_ATTEMPT;
    }

    /**
       Moon blocker (following suit): the shooter is winning a trick with
       points in it. If we can beat them, we take those points ourselves,
       which stops them getting all 26. Returns null otherwise.
    */
    private Card moonBlockerFollow(List<Card> legal, int winRank,
            int winnerSeat, int points) {
        if (shooter != winnerSeat || points == 0) {
            return null;
        }
        Card top = highest(legal);
        if (top.getRank() > winRank) {
            return top;
        }
        return null;
    }

    /**
       Moon blocker (discarding): never feed points to the shooter. If
       someone else is winning, return null so smartDump gives THEM the
       points, which also stops the moon.
    */
    private Card moonBlockerDiscard(List<Card> legal, int winnerSeat) {
        if (shooter != winnerSeat) {
            return null;
        }
        return highestNoPoints(legal);  // null if we only have point cards
    }

    /** Moon shooter (leading): lead our strongest card. */
    private Card moonShooterLead(List<Card> legal) {
        return highest(legal);
    }

    /** Moon shooter (following): win if we can, else go low. */
    private Card moonShooterFollow(List<Card> legal, int winRank) {
        Card top = highest(legal);
        if (top.getRank() > winRank) {
            return top;
        }
        return lowest(legal);
    }

    /**
       Moon shooter (discarding): we can't win this trick, so throw a low
       card with no points (points here would go to someone else).
    */
    private Card moonShooterDiscard(List<Card> legal) {
        Card safe = lowestNoPoints(legal);
        if (safe != null) {
            return safe;
        }
        return lowest(legal);
    }
}
