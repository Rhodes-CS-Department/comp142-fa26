package hearts.players;

import hearts.*;
import java.util.ArrayList;
import java.util.List;

public class RakshaPlayer implements Player{

    public RakshaPlayer(){
        
    }
    public boolean isHuman(){
        return false;
    }

    public int bestMove(Card c, GameState s){
        int score = c.getRank();
        List <Card> trick = s.currentTrick();
        Suit currentSuit = s.getLeadingSuit();

        if (!trick.isEmpty() && c.getSuit() == currentSuit){
            int highest = -1;
            for (Card card: trick){
                if (card.getSuit() == currentSuit && card.getRank() > highest){
                    highest = card.getRank();
                }
            }
          
            if (c.getRank() > highest){
                score += 100;
            }
        }

        if (c.getSuit() == Suit.SPADES && c.getRank() == 12){
            score +=200;
        }
        if (c.getSuit() == Suit.HEARTS && currentSuit != Suit.HEARTS){
            score += 10;
        }
        if (c.getSuit() == Suit.SPADES && c.getRank() > 12){
            score +=100;
        }
        return score;

        

    }

    public Card play(GameState s, List<Card> hand){
        Card bestCard = null;
        int bestScore = Integer.MAX_VALUE;
        for (Card c: hand){
            if(Rules.playValid(s, hand, c)){
                int score = bestMove(c,s);
                if (score < bestScore){
                    bestScore = score;
                    bestCard = c;

                }
            }

        }
        return bestCard;
    }

    public Card [] pass (GameState s, List<Card> hand){
        List<Card> cards = new ArrayList<Card>(hand);
        Card [] passed = new Card[3];
        for (int i = 0; i < 3; i ++){
            Card worst = cards.get(0);
            int highest = -1;
            for (Card c: cards){
                int score = c.getRank();
                if (c.getSuit() == Suit.SPADES){
                    score += 10;
                }
                if (c.getSuit() == Suit.SPADES && c.getRank() == 12){
                    score += 100;
                }
                if (c.getSuit() == Suit.HEARTS){
                    score += 10;
                }
                if (score > highest){
                    highest = score;
                    worst = c;
                }
            }
            passed[i] = worst;
            cards.remove(worst);

        }
        return passed;

    }


}