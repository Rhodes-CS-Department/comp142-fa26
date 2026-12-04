package hearts.players;

import hearts.*;

import java.util.ArrayList;
import java.util.List;

public class NotSoIntelligentPlayer implements Player {
    private final Card queenOfSpades = new Card(12, Suit.SPADES);

    public boolean isHuman() {
        return false;
    }

    public Card[] pass(GameState state, List<Card> hand) {
        ArrayList<Card> remaining = new ArrayList<Card>(hand);
        Card[] passed = new Card[3];

        for (int i = 0; i < passed.length; i++) {
            Card card = chooseDiscard(remaining, false);
            passed[i] = card;
            remaining.remove(card);
        }
        return passed;
    }

    // Finds the legal cards and chooses a strategy for the current trick.
    public Card play(GameState state, List<Card> hand) {
        ArrayList<Card> legalCards = new ArrayList<Card>();
        for (Card card : hand) {
            if (Rules.playValid(state, hand, card)) {
                legalCards.add(card);
            }
        }
        if (legalCards.size() == 1) {
            return legalCards.get(0);
        }

        List<Card> trick = state.currentTrick();
        if (trick.isEmpty()) {
            return chooseLead(legalCards);
        }

        Suit ledSuit = trick.get(0).getSuit();
        // When we can follow suit, every legal card has the led suit.
        if (legalCards.get(0).getSuit() == ledSuit) {
            return followSuit(legalCards, trick, ledSuit);
        }

        // When we are out of the led suit, get rid of a risky card.
        return chooseDiscard(legalCards, queenWasPlayed(state, trick));
    }

    // Leads with a low card and prefers one that carries zero penalty points.
    private Card chooseLead(List<Card> legalCards) {
        Card lowest = legalCards.get(0);
        Card lowestWithoutPoints = null;

        for (Card card : legalCards) {
            if (card.getRank() < lowest.getRank()) {
                lowest = card;
            }
            if (!hasPoints(card)) {
                if (lowestWithoutPoints == null || card.getRank() < lowestWithoutPoints.getRank()) {
                    lowestWithoutPoints = card;
                }
            }
        }

        if (lowestWithoutPoints != null) {
            return lowestWithoutPoints;
        }
        return lowest;
    }

    // Plays the highest card that will lose, or sheds a high card on a safe last turn.
    private Card followSuit(List<Card> legalCards, List<Card> trick, Suit ledSuit) {
        int rankToBeat = 0;
        for (Card card : trick) {
            if (card.getSuit() == ledSuit && card.getRank() > rankToBeat) {
                rankToBeat = card.getRank();
            }
        }

        Card lowest = legalCards.get(0);
        Card highestLosing = null;
        Card highestSafe = null;
        boolean lastOnZeroPointTrick = trick.size() == 3 && Rules.trickPoint(trick) == 0;

        for (Card card : legalCards) {
            if (card.getRank() < lowest.getRank()) {
                lowest = card;
            }
            if (card.getRank() < rankToBeat) {
                if (highestLosing == null || card.getRank() > highestLosing.getRank()) {
                    highestLosing = card;
                }
            }
            if (lastOnZeroPointTrick && !hasPoints(card)) {
                if (highestSafe == null || card.getRank() > highestSafe.getRank()) {
                    highestSafe = card;
                }
            }
        }

        // On the last turn, a card worth zero can only win a zero-point trick.
        // This is a safe chance to get rid of a high card.
        if (highestSafe != null) {
            return highestSafe;
        }
        if (highestLosing != null) {
            return highestLosing;
        }
        return lowest;
    }

    // Chooses the card with the highest discard priority. 
    private Card chooseDiscard(List<Card> cards, boolean queenPlayed) {
        Card best = cards.get(0);
        for (Card card : cards) {
            if (discardPriority(card, queenPlayed) > discardPriority(best, queenPlayed)) {
                best = card;
            }
        }
        return best;
    }

    // Gives riskier cards a higher priority for passing or discarding.
    private int discardPriority(Card card, boolean queenPlayed) {
        if (card.equals(queenOfSpades)) {
            return 100;
        }
        // The king and ace of spades can take the queen's 13 points.
        if (!queenPlayed && card.getSuit() == Suit.SPADES && card.getRank() > 12) {
            return 40 + card.getRank();
        }
        if (card.getSuit() == Suit.HEARTS) {
            return 20 + card.getRank();
        }
        return card.getRank();
    }

    // Checks the current and completed tricks for the queen of spades. 
    private boolean queenWasPlayed(GameState state, List<Card> trick) {
        if (trick.contains(queenOfSpades)) {
            return true;
        }
        for (List<Card> pastTrick : state.previousTricks()) {
            if (pastTrick.contains(queenOfSpades)) {
                return true;
            }
        }
        return false;
    }

    // Returns true for a heart or the queen of spades. 
    private boolean hasPoints(Card card) {
        return card.getSuit() == Suit.HEARTS || card.equals(queenOfSpades);
    }
}