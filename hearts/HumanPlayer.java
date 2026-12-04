package hearts;

import java.util.List;
import java.util.Scanner;

/**
 * A human player. When the game has a window, the human clicks cards in it;
 * otherwise they type choices at the console.
 */
public class HumanPlayer implements Player {
    private Scanner scan;
    private GUI gui;
    private int seat;

    /** Called by the Engine so this player can choose cards by clicking. */
    void useGUI(GUI gui, int seat) {
        this.gui = gui;
        this.seat = seat;
    }

    private Scanner scanner() {
        if (scan == null) {
            scan = new Scanner(System.in);
        }
        return scan;
    }

    private void printHand(List<Card> hand) {
        for (int i = 0; i < hand.size(); i++) {
            System.out.println(i + ": " + hand.get(i));
        }
    }

    public Card play(GameState s, List<Card> hand) {
        if (gui != null) {
            return gui.choosePlay(seat, s);
        }
        Scanner scan = scanner();
        printHand(hand);
        System.out.println("Choose a card (# in hand): ");
        int index = scan.nextInt();
        while (index < 0 || index >= hand.size()
                || !Rules.playValid(s, hand, hand.get(index))) {
            System.out.println("You can't play that; choose again: ");
            index = scan.nextInt();
        }
        return hand.get(index);
    }

    public Card[] pass(GameState s, List<Card> hand) {
        if (gui != null) {
            return gui.choosePass(seat);
        }
        Scanner scan = scanner();
        printHand(hand);
        System.out.println("Choose first card to pass(# in hand): ");
        int firstIndex = scan.nextInt();
        Card first = hand.get(firstIndex);
        System.out.println("Choose second card to pass(# in hand): ");
        int secondIndex = scan.nextInt();
        Card second = hand.get(secondIndex);
        System.out.println("Choose third card to pass(# in hand): ");
        int thirdIndex = scan.nextInt();
        Card third = hand.get(thirdIndex);
        return new Card[]{first, second, third};
    }

    public boolean isHuman() {
        return true;
    }
}
