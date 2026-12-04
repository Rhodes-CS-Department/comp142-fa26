package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;

public class NeelPlayer implements Player{

    private static final Card ACE_SPADES = new Card(14, Suit.SPADES);
    private static final Card KING_SPADES = new Card(13, Suit.SPADES);
    private static final Card QUEEN_SPADES = new Card(12, Suit.SPADES);

    public NeelPlayer() {
    }

    public boolean isHuman() {
        return false;
    }

    public Card play(GameState s, List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (Card c : hand) 
        {
            if (Rules.playValid(s, hand, c)) 
            {
                legal.add(c);
            }
        }
        List<Card> trick = s.currentTrick();

        if (legal.contains(QUEEN_SPADES) && !trick.isEmpty() && queenIsSafe(trick)) 
        {
            return QUEEN_SPADES;
        }

        if (trick.isEmpty()) {
            return lowest(legal);
        }

        if (trick.size() == 3 && Rules.trickPoint(trick) == 0) {
            List<Card> noQueen = new ArrayList<>(legal);
            noQueen.remove(QUEEN_SPADES);
            if (!noQueen.isEmpty()) {
                return highest(noQueen);
            }
            return highest(legal);
        }

        List<Card> losing = new ArrayList<>();
        int top = highestLeadRank(trick);
        Suit lead = trick.get(0).getSuit();
        for (Card c : legal) {
            if (!(c.getSuit() == lead && c.getRank() > top)) {
                losing.add(c);
            }
        }
        if (!losing.isEmpty()) {
            return highest(losing);
        }

        return lowest(legal);
    }

    public Card[] pass(GameState s, List<Card> hand) {

        List<Card> chosen = new ArrayList<Card>();
        boolean hasQueen = hand.contains(QUEEN_SPADES);
        int[] counts = suitCounts(hand);
        int spadeCount = counts[2];

        if (!hasQueen || spadeCount >= 4) {
            addIfHeld(hand, chosen, ACE_SPADES);
            addIfHeld(hand, chosen, KING_SPADES);
        }

        counts = suitCounts(remaining(hand, chosen));

        while (chosen.size() < 3) {
            int room = 3 - chosen.size();
            int best = -1;
            for (int i = 0; i < 4; i++) {
                if (counts[i] >= 1 && counts[i] <= room && (best == -1 || counts[i] < counts[best])) {
                    best = i;
                }
            }
            if (best == -1) {
                break;
            }
            for (Card c : remaining(hand, chosen)) {
                if (suitIndex(c) == best) {
                    chosen.add(c);
                }
            }
            counts[best] = 0;
        }

         while (chosen.size() < 3) {
            List<Card> remaining = remaining(hand, chosen);
            Card best = null;
            for (Card c : remaining) {
                if (c.getSuit() == Suit.HEARTS
                        && (best == null || c.getRank() > best.getRank())) {
                    best = c;
                }
            }
            if (best == null) {
                for (Card c : remaining) {
                    if (best == null || c.getRank() > best.getRank()) {
                        best = c;
                    }
                }
            }
            chosen.add(best);
        }
        Card[] pass = new Card[] {chosen.get(0), chosen.get(1), chosen.get(2)};
        return pass; 
    }

    private int[] suitCounts(List<Card> cards) {
        int[] counts = new int[4];
        for (Card c : cards) {
            if (c.getSuit() == Suit.CLUBS) {
                counts[0]++;
            }
            if (c.getSuit() == Suit.DIAMONDS) {
                counts[1]++;
            }
            if (c.getSuit() == Suit.SPADES) {
                counts[2]++;
            }
            if (c.getSuit() == Suit.HEARTS) {
                counts[3]++;
            }
        }
        return counts;
    }

      private int suitIndex(Card c) {
        if (c.getSuit() == Suit.CLUBS) {
            return 0;
        }
        if (c.getSuit() == Suit.DIAMONDS) {
            return 1;
        }
        if (c.getSuit() == Suit.SPADES) {
            return 2;
        }
        return 3;
    }

    private void addIfHeld(List<Card> hand, List<Card> chosen, Card c) {
        if (hand.contains(c) && !chosen.contains(c) && chosen.size() < 3) {
            chosen.add(c);
        }
    }

    private List<Card> remaining(List<Card> hand, List<Card> chosen) {
        List<Card> result = new ArrayList<>();
        for (Card c : hand) {
            if (!chosen.contains(c)) {
                result.add(c);
            }
        }
        return result;
    }


    private boolean queenIsSafe(List<Card> trick) {
        if (trick.get(0).getSuit() != Suit.SPADES) {
            return true;
        }
        return highestLeadRank(trick) > QUEEN_SPADES.getRank();
    }

    private int highestLeadRank(List<Card> trick) {
        Suit lead = trick.get(0).getSuit();
        int top = 0;
        for (Card c : trick) {
            if (c.getSuit() == lead && c.getRank() > top) {
                top = c.getRank();
            }
        }
        return top;
    }


    private Card highest(List<Card> cards)
    {
        Card best = cards.get(0);
        for (Card c : cards) {
            if (c.getRank() > best.getRank() || (c.getRank() == best.getRank() && c.getSuit() == Suit.HEARTS)) 
            {
                best = c;
            }
        }
        return best;
    }

    private Card lowest(List<Card> cards) 
    {
        Card best = cards.get(0);
        for (Card c : cards) 
        {
            if (c.getRank() < best.getRank()) 
            {

                best = c;
            }
        }
        return best;
    }
}
