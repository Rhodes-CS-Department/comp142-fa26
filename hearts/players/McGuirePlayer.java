package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;

public class McGuirePlayer implements Player{

    private static final Card QUEEN_OF_SPADES = new Card(12, Suit.SPADES);

    public boolean isHuman() {
        return false;
    }
    
    public Card[] pass(GameState s, List<Card> hand) {
            List<Card> remaining = new ArrayList<>(hand);
            Card[] result = new Card[3];

            for (int i = 0; i < 3; i++) {
                result[i] = worstCard(remaining, remaining);
                remaining.remove(result[i]);
            }
            return result;
        }



    public Card play(GameState s, List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (Card c : hand) {
            if (Rules.playValid(s, hand, c)) {
                legal.add(c);
            }
        }

        if (s.currentTrick().isEmpty()) {
            return safestLead(s, hand, legal);
        }

        if (legal.get(0).getSuit() != s.getLeadingSuit()) {
            return discard(legal, hand);
        }

        int winning = 0;
        for (Card c : s.currentTrick()) {
            if (c.getSuit() == s.getLeadingSuit() && c.getRank() > winning) {
                winning = c.getRank();
            }
        }

        Card duck = null;
        for (Card c : legal) {
            if (c.getRank() < winning) {
                duck = c; 
            }
        }

        boolean last = s.currentTrick().size() == 3;
        boolean free = Rules.trickPoint(s.currentTrick()) == 0;

        if (last && (free || duck == null)) {
            Card high = legal.get(legal.size() - 1);
            if (high.equals(QUEEN_OF_SPADES) && legal.size() > 1) {
                high = legal.get(legal.size() - 2);
            }
            if (duck != null && duck.equals(QUEEN_OF_SPADES)) {
                return duck;
            }
            return high;
        }

        if (duck != null) {
            return duck;
        }
        return lowest(legal);
    }

    private Card safestLead(GameState s, List<Card> hand, List<Card> legal) {
        List<Card> seen = new ArrayList<>(hand);
        for (List<Card> trick : s.previousTricks()) {
            seen.addAll(trick);
        }
        boolean queenGone = seen.contains(QUEEN_OF_SPADES);
        Card best = null;
        double bestRisk = 100;
        for (Card c : legal) {
            int lower = 0;
            int unseen = 0;
            for (int rank = 2; rank <= 14; rank++) {
                if (!seen.contains(new Card(rank, c.getSuit()))) {
                    unseen++;
                    if (rank < c.getRank()) {
                        lower++;
                    }
                }
            }
            double risk = unseen == 0 ? 2.0 : (double) lower / unseen;
            if (c.getSuit() == Suit.SPADES && !queenGone) {
                if (c.getRank() >= 12) {
                    risk += 5;
                } else if (numBelow(hand, Suit.SPADES, 12)
                        == numBelow(hand, Suit.SPADES, 15)) {
                    risk -= 5;
                }
            }
            risk += c.getRank() / 1000.0;
            if (risk < bestRisk) {
                best = c;
                bestRisk = risk;
            }
        }
        return best;
    }


        private Card discard(List<Card> legal, List<Card> hand) {
        Card worst = legal.get(0);
        for (Card c : legal) {
            if (discardScore(c, hand) > discardScore(worst, hand)) {
                worst = c;
            }
        }
        return worst;
    }

    private int discardScore(Card c, List<Card> hand) {
        if (c.equals(QUEEN_OF_SPADES)) {
            return 1000;
        }
        if (c.getSuit() == Suit.SPADES && c.getRank() > 12
                && numBelow(hand, Suit.SPADES, 12) < 4) {
            return 500 + c.getRank();
        }
        if (c.getSuit() == Suit.HEARTS) {
            return 100 + 10 * c.getRank();
        }
        return 10 * c.getRank() - 3 * numBelow(hand, c.getSuit(), 15);
    }


    public Card worstCard(List<Card> cards, List<Card> hand){
        Card worst = cards.get(0);
            for (Card c : cards) {
                if (passDanger(c, hand) > passDanger(worst, hand)) {
                    worst = c;
                }
            }
            return worst;
    }
    
    private int passDanger(Card c, List<Card> hand) {
        int rank = c.getRank();

        if (c.getSuit() == Suit.SPADES) {
            if (rank >= 12 && numBelow(hand, Suit.SPADES, 12) < 4) {
                if (rank == 12) {
                    return 120;
                }
                return 100 + rank;
            }
            return 0;
        }

        if (c.getSuit() == Suit.HEARTS) {
            return 2 * rank;
        }

        int length = numBelow(hand, c.getSuit(), 15);
        return 2 * rank + 5 * Math.max(0, 4 - length);
    }


    private int numBelow(List<Card> cards, Suit suit, int limit) {
        int num = 0;
        for (Card c : cards) {
            if (c.getSuit() == suit && c.getRank() < limit) {
                num++;
            }
        }
        return num;
    }

    private Card lowest(List<Card> cards) {
            Card result = cards.get(0);
            for (Card c : cards) {
                if (c.getRank() < result.getRank()) {
                    result = c;
                }
            }
            return result;
        }


}