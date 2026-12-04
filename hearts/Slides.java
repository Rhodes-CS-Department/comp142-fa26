package hearts;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Draws the tournament slides as 1920x1080 PNGs (16:9, ready for Google
 * Slides): how the tournament works, the standings, and the finalists.
 */
public class Slides {
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;
    private static final int LEFT = 110;
    private static final int RIGHT = WIDTH - 110;
    static final int FINALISTS = 4;

    private static final Color SURFACE = new Color(0xfcfcfb);
    private static final Color CARD_SURFACE = new Color(0xf2f1ec);
    private static final Color TEXT_PRIMARY = new Color(0x0b0b0b);
    private static final Color TEXT_SECONDARY = new Color(0x52514e);
    private static final Color TEXT_MUTED = new Color(0x7a7974);
    private static final Color GRID = new Color(0xdedcd5);
    private static final Color ACCENT = new Color(0x2a78d6);
    private static final Color OTHER_BAR = new Color(0xbdbbb4);
    private static final String FONT = Font.SANS_SERIF;

    /**
     * What makes each finalist distinctive, written from reading its code:
     * a one-line summary, then three specifics.
     */
    private static final Map<String, String[]> FINALIST_NOTES = Map.of(
            "QueenDodgerPlayer", new String[]{
                "A simulator: before each card, it plays out the rest of the hand "
                    + "thousands of times.",
                "Rebuilds the hand so far: who is out of which suit, and where its own "
                    + "passed cards went.",
                "Deals the unseen cards every way that fits, tries each legal card, and "
                    + "picks the best average result.",
                "Keeps the queen of spades only with enough low spades to hide behind.",
            },
            "Nyanyona", new String[]{
                "Also a simulator, but it plays the scoreboard, not just the hand.",
                "Tracks everyone's game totals itself and prefers outcomes that push "
                    + "points onto the leader.",
                "Starts from a simple rule and switches cards only when simulations show "
                    + "a clear gain.",
                "Its imagined opponents sometimes go for the moon, so it isn't caught "
                    + "off guard.",
            },
            "McGuirePlayer", new String[]{
                "No simulation: sharp hand-written rules, and the fastest finalist "
                    + "(under 4 ms a move).",
                "Leads the card least likely to win, judging by how many lower cards are "
                    + "still unseen.",
                "Hunts the queen by leading spades when it holds nothing as high as her.",
                "Ducks with its highest losing card; when last on a pointless trick, "
                    + "wins it to unload a high card.",
            },
            "HeartsBreaker", new String[]{
                "Rules plus a memory: it tracks every card, every void, and everyone's "
                    + "points this hand.",
                "Passes to empty out short clubs or diamonds, and always keeps its 2–4 "
                    + "of hearts as safe losers.",
                "Spots an opponent's moon shot early and takes a point trick to stop it.",
                "Goes for the moon itself once it holds every point so far (20 or more).",
            });

    /**
     * Each finalist's author, as shown on the finalists slide. Fill these in
     * before drawing the slides; a missing name leaves the byline off.
     */
    private static final Map<String, String> AUTHORS = Map.of(
            "QueenDodgerPlayer", "Afia",
            "Nyanyona", "Janona",
            "McGuirePlayer", "Max",
            "HeartsBreaker", "Eman");

    /** Writes format.png, standings.png, and (if notes exist) finalists.png. */
    static void writeAll(Path dir, List<Tournament.Standing> standings, int matchCount)
            throws IOException {
        save(formatSlide(standings.size(), matchCount, standings.get(0).matches),
                dir.resolve("1-format.png"));
        save(standingsSlide(standings, matchCount), dir.resolve("2-standings.png"));
        boolean haveNotes = true;
        for (int i = 0; i < FINALISTS; i++) {
            haveNotes &= FINALIST_NOTES.containsKey(standings.get(i).name);
        }
        if (haveNotes) {
            save(finalistsSlide(standings), dir.resolve("3-finalists.png"));
        } else {
            System.out.println("No notes yet for every finalist, so 3-finalists.png was skipped.");
        }
    }

    // =====================================================================
    // Slide 1: how the tournament works
    // =====================================================================

    static BufferedImage formatSlide(int entrants, int matchCount, int matchesEach) {
        BufferedImage image = newSlide();
        Graphics2D g = graphics(image);
        int groups = matchCount / 6;

        title(g, "How the tournament works",
                "A round robin: every player meets every possible set of opponents, "
                + "in every seating, the same number of times.");

        // The arithmetic, as four steps.
        String[][] steps = {
            {String.valueOf(entrants), "players"},
            {String.valueOf(groups), "groups of 4", "every possible foursome"},
            {"× 6", "seatings", "every way to sit around the table"},
            {String.format(Locale.US, "%,d", matchCount), "matches",
                matchesEach + " for each player"},
        };
        int stepTop = 230;
        int stepWidth = 360;
        int gap = (RIGHT - LEFT - 4 * stepWidth) / 3;
        for (int i = 0; i < steps.length; i++) {
            int x = LEFT + i * (stepWidth + gap);
            g.setColor(CARD_SURFACE);
            g.fillRoundRect(x, stepTop, stepWidth, 200, 24, 24);
            g.setColor(i == 3 ? ACCENT : TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.BOLD, 72));
            centerText(g, steps[i][0], x + stepWidth / 2, stepTop + 98);
            g.setColor(TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.BOLD, 30));
            centerText(g, steps[i][1], x + stepWidth / 2, stepTop + 142);
            if (steps[i].length > 2) {
                g.setColor(TEXT_SECONDARY);
                g.setFont(new Font(FONT, Font.PLAIN, 22));
                centerText(g, steps[i][2], x + stepWidth / 2, stepTop + 176);
            }
            if (i < steps.length - 1) {
                g.setColor(TEXT_MUTED);
                g.setFont(new Font(FONT, Font.BOLD, 40));
                centerText(g, "→", x + stepWidth + gap / 2, stepTop + 114);
            }
        }

        // The six seatings of one example group.
        int tablesTop = 500;
        g.setColor(TEXT_PRIMARY);
        g.setFont(new Font(FONT, Font.BOLD, 28));
        g.drawString("The 6 seatings for one group (A, B, C, D)", LEFT, tablesTop);
        g.setColor(TEXT_SECONDARY);
        g.setFont(new Font(FONT, Font.PLAIN, 22));
        g.drawString("Seating matters because you pass to your neighbors, so everyone "
                + "sits next to everyone, on both sides, equally often.", LEFT, tablesTop + 34);
        String[][] seatings = {
            {"A", "B", "C", "D"}, {"A", "B", "D", "C"}, {"A", "C", "B", "D"},
            {"A", "C", "D", "B"}, {"A", "D", "B", "C"}, {"A", "D", "C", "B"},
        };
        int tableGap = (RIGHT - LEFT) / 6;
        for (int i = 0; i < 6; i++) {
            drawTable(g, LEFT + tableGap * i + tableGap / 2, tablesTop + 182, seatings[i]);
        }

        // The rules of each match.
        int rulesTop = 870;
        String[][] rules = {
            {"Each match", "Play to 100 points; lowest score wins."},
            {"Ranking", "Most matches won (ties for lowest split the win)."},
            {"Time limit", "0.1 s per move; slower moves become an automatic move."},
            {"The final", "The top " + FINALISTS + " meet in a live final."},
        };
        int ruleWidth = (RIGHT - LEFT - 3 * 30) / 4;
        for (int i = 0; i < rules.length; i++) {
            int x = LEFT + i * (ruleWidth + 30);
            g.setColor(ACCENT);
            g.fillRect(x, rulesTop, 6, 112);
            g.setColor(TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.BOLD, 26));
            g.drawString(rules[i][0], x + 24, rulesTop + 30);
            g.setColor(TEXT_SECONDARY);
            g.setFont(new Font(FONT, Font.PLAIN, 23));
            drawWrapped(g, rules[i][1], x + 24, rulesTop + 66, ruleWidth - 40, 30);
        }
        g.dispose();
        return image;
    }

    /** A round table seen from above, with four seats. */
    private static void drawTable(Graphics2D g, int cx, int cy, String[] seats) {
        int r = 62;
        g.setColor(new Color(0x1b7a52));
        g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
        // Seats: bottom, left, top, right, as in the game window.
        int[][] offsets = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}};
        for (int i = 0; i < 4; i++) {
            int sx = cx + offsets[i][0] * (r + 30);
            int sy = cy + offsets[i][1] * (r + 30);
            g.setColor(i == 0 ? ACCENT : TEXT_SECONDARY);
            g.fillOval(sx - 24, sy - 24, 48, 48);
            g.setColor(Color.WHITE);
            g.setFont(new Font(FONT, Font.BOLD, 26));
            centerText(g, seats[i], sx, sy + 10);
        }
    }

    // =====================================================================
    // Slide 2: standings
    // =====================================================================

    static BufferedImage standingsSlide(List<Tournament.Standing> standings, int matchCount) {
        BufferedImage image = newSlide();
        Graphics2D g = graphics(image);
        title(g, "Final standings", String.format(Locale.US,
                "%d players · %,d matches · %d matches each", standings.size(),
                matchCount, standings.get(0).matches));

        int rankRight = LEFT + 44;
        int nameX = LEFT + 74;
        int barLeft = 600;
        int barRight = 1400;
        int placeX = 1580;
        int pointsX = 1745;
        int headerY = 262;
        int rowTop = 290;
        int rowHeight = 64;
        int barThickness = 34;

        double maxPercent = 0;
        for (Tournament.Standing s : standings) {
            maxPercent = Math.max(maxPercent, s.winPercent());
        }
        double scaleMax = Math.max(30, Math.ceil(maxPercent / 10) * 10);

        g.setFont(new Font(FONT, Font.BOLD, 24));
        g.setColor(TEXT_SECONDARY);
        g.drawString("Matches won", barLeft, headerY);
        centerText(g, "Avg place", placeX, headerY);
        centerText(g, "Points / round", pointsX, headerY);

        // Even-chance reference line at 25%.
        int rowsBottom = rowTop + standings.size() * rowHeight;
        int evenX = barLeft + (int) Math.round((barRight - barLeft) * 25 / scaleMax);
        g.setColor(GRID);
        g.setStroke(new BasicStroke(2));
        g.drawLine(evenX, rowTop - 6, evenX, rowsBottom - 8);
        g.setStroke(new BasicStroke(1));
        g.setColor(TEXT_MUTED);
        g.setFont(new Font(FONT, Font.PLAIN, 22));
        centerText(g, "25% = even chance", evenX, rowsBottom + 22);

        for (int i = 0; i < standings.size(); i++) {
            Tournament.Standing s = standings.get(i);
            int centerY = rowTop + i * rowHeight + rowHeight / 2;
            int baseline = centerY + 11;
            boolean finalist = i < FINALISTS;

            if (i == FINALISTS) {
                g.setColor(GRID);
                g.drawLine(LEFT, centerY - rowHeight / 2, RIGHT, centerY - rowHeight / 2);
            }

            g.setColor(finalist ? TEXT_PRIMARY : TEXT_SECONDARY);
            g.setFont(new Font(FONT, Font.BOLD, 30));
            rightText(g, Integer.toString(i + 1), rankRight, baseline);
            g.setFont(new Font(FONT, finalist ? Font.BOLD : Font.PLAIN, 30));
            g.setColor(TEXT_PRIMARY);
            g.drawString(s.name, nameX, baseline);

            int length = (int) Math.round((barRight - barLeft) * s.winPercent() / scaleMax);
            g.setColor(finalist ? ACCENT : OTHER_BAR);
            g.fill(bar(barLeft, centerY - barThickness / 2, length, barThickness, 6));

            g.setColor(TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.BOLD, 28));
            g.drawString(String.format(Locale.US, "%.1f%%", s.winPercent()),
                    barLeft + length + 14, baseline);

            g.setColor(TEXT_SECONDARY);
            g.setFont(new Font(FONT, Font.PLAIN, 28));
            centerText(g, String.format(Locale.US, "%.2f", s.averagePlace()), placeX, baseline);
            centerText(g, String.format(Locale.US, "%.2f", s.pointsPerRound()), pointsX,
                    baseline);
        }

        int footY = HEIGHT - 50;
        g.setColor(ACCENT);
        g.fillRoundRect(LEFT, footY - 20, 26, 26, 6, 6);
        g.setColor(TEXT_SECONDARY);
        g.setFont(new Font(FONT, Font.PLAIN, 24));
        g.drawString("Top " + FINALISTS + " advance to the live final", LEFT + 40, footY);
        g.setColor(TEXT_MUTED);
        rightText(g, "Ranked by matches won. Lower place and points are better.", RIGHT, footY);
        g.dispose();
        return image;
    }

    // =====================================================================
    // Slide 3: the finalists
    // =====================================================================

    static BufferedImage finalistsSlide(List<Tournament.Standing> standings) {
        BufferedImage image = newSlide();
        Graphics2D g = graphics(image);
        title(g, "Meet the finalists", "What makes each of the top " + FINALISTS
                + " players tick");

        int gap = 28;
        int cardWidth = (RIGHT - LEFT - gap) / 2;
        int top = 196;
        int cardHeight = (HEIGHT - 30 - top - gap) / 2;
        for (int i = 0; i < FINALISTS; i++) {
            Tournament.Standing s = standings.get(i);
            String[] notes = FINALIST_NOTES.get(s.name);
            int x = LEFT + (i % 2) * (cardWidth + gap);
            int y = top + (i / 2) * (cardHeight + gap);
            g.setColor(CARD_SURFACE);
            g.fillRoundRect(x, y, cardWidth, cardHeight, 24, 24);
            g.setColor(ACCENT);
            g.fillRoundRect(x, y, 10, cardHeight, 10, 10);

            g.setColor(TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.BOLD, 36));
            g.drawString("#" + (i + 1) + "  " + s.name, x + 44, y + 56);
            g.setColor(TEXT_SECONDARY);
            g.setFont(new Font(FONT, Font.PLAIN, 22));
            rightText(g, String.format(Locale.US, "%.1f%% of matches won", s.winPercent()),
                    x + cardWidth - 36, y + 54);
            int textTop = y + 104;
            String author = AUTHORS.get(s.name);
            if (author != null) {
                g.setColor(ACCENT);
                g.setFont(new Font(FONT, Font.BOLD, 25));
                g.drawString("by " + author, x + 44, y + 90);
                textTop = y + 132;
            }

            g.setColor(TEXT_PRIMARY);
            g.setFont(new Font(FONT, Font.ITALIC, 25));
            int textY = drawWrapped(g, notes[0], x + 44, textTop, cardWidth - 88, 31);

            g.setFont(new Font(FONT, Font.PLAIN, 22));
            textY += 12;
            for (int b = 1; b < notes.length; b++) {
                g.setColor(ACCENT);
                g.fillOval(x + 46, textY - 12, 9, 9);
                g.setColor(TEXT_SECONDARY);
                textY = drawWrapped(g, notes[b], x + 70, textY, cardWidth - 114, 28) + 8;
            }
        }
        g.dispose();
        return image;
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private static BufferedImage newSlide() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(SURFACE);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        g.dispose();
        return image;
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static void title(Graphics2D g, String title, String subtitle) {
        g.setColor(TEXT_PRIMARY);
        g.setFont(new Font(FONT, Font.BOLD, 56));
        g.drawString(title, LEFT, 118);
        g.setColor(TEXT_SECONDARY);
        g.setFont(new Font(FONT, Font.PLAIN, 28));
        g.drawString(subtitle, LEFT, 168);
    }

    private static void save(BufferedImage image, Path file) throws IOException {
        ImageIO.write(image, "png", file.toFile());
    }

    /** A horizontal bar with square left corners and rounded right corners. */
    private static Path2D bar(int x, int y, int length, int height, int radius) {
        int r = Math.min(radius, length / 2);
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x, y);
        p.lineTo(x + length - r, y);
        p.quadTo(x + length, y, x + length, y + r);
        p.lineTo(x + length, y + height - r);
        p.quadTo(x + length, y + height, x + length - r, y + height);
        p.lineTo(x, y + height);
        p.closePath();
        return p;
    }

    /** Draws text wrapped to maxWidth; returns the baseline after the last line. */
    private static int drawWrapped(Graphics2D g, String text, int x, int y, int maxWidth,
            int lineHeight) {
        FontMetrics fm = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String attempt = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(attempt) > maxWidth && line.length() > 0) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(attempt);
            }
        }
        lines.add(line.toString());
        for (String l : lines) {
            g.drawString(l, x, y);
            y += lineHeight;
        }
        return y;
    }

    private static void centerText(Graphics2D g, String text, int centerX, int baseline) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, centerX - fm.stringWidth(text) / 2, baseline);
    }

    private static void rightText(Graphics2D g, String text, int rightX, int baseline) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, rightX - fm.stringWidth(text), baseline);
    }
}
