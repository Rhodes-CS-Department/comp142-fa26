package hearts.players;

import hearts.*;

import java.util.List;

import java.util.ArrayList;

public class Mansurplayer implements Player {

    public boolean isHuman() {
        return false;
    }

    public Card play(GameState s, List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (Card i : hand) {
            if (Rules.playValid(s, hand, i)) {
                legal.add(i);
        }
    }

    List<Card> candidates = legal;

    if (s.currentTrick().isEmpty()) {
        List<Card> noHearts = new ArrayList<>();
        for (Card i : legal) {
            if (i.getSuit() != Suit.HEARTS) {
                noHearts.add(i);
            }
        }
        if (noHearts.size() > 0) {
            candidates = noHearts;
        }
    }
    
    Card lowest = candidates.get(0);
    for (Card i : candidates) {
        if(i.getRank() < lowest.getRank()) {
            lowest = i;
        }
    }
    return lowest;
    }
    
    public Card[] pass(GameState s, List<Card> hand) {
        List<Card> copy = new ArrayList<>(hand); 
        Card[] result = new Card[3];
        
        for (int i = 0; i < 3; i++) {
            Card highest = copy.get(0);
            for (Card j : copy) {
                if (j.getRank() > highest.getRank()) {
                    highest = j;
            }
        } 
        result[i] = highest;
        copy.remove(highest);
    }
        return result;
    }

}
