package hearts.players;

import hearts.*;
import java.util.List;



public class PeytonPlayer2 implements Player {
    
    public boolean isHuman(){
        return false;
    }



public Card play(GameState s, List<Card> hand){

    Card BestGiven = null;
    int lowest = Integer.MAX_VALUE;

    for (Card card: hand) {

        if (Rules.playValid(s, hand, card)) {

            int riskVariable = 0; 

            //add set to risk and try to avoid high cards

            riskVariable = card.getRank() * 2;

            //avoid hearts 
            if (card.getSuit() == Suit.HEARTS) {
                riskVariable += 10;
            }


            //avoid queen of spades

            if(card.getSuit() == Suit.SPADES && card.getRank() == 12){
                riskVariable += 200;

            }

            if (riskVariable < lowest){
                lowest = riskVariable;
                BestGiven = card;
            }
        }
    }

    return BestGiven;

}

    public Card[] pass(GameState s, List<Card> hand){
        
        return new Card[] {
            hand.get(0),
            hand.get(hand.size() - 1),
            hand.get(hand.size() / 2)
        };
    }

    

}
