package com.codex.carbonaudio;

/** The flags of the countries in stations.txt in SIZE by SIZE dots, of which a round display shows those in its circle. */
final class Flags {
    static final int SIZE = 17;
    private static final int MIDDLE = SIZE / 2;
    private static final int WHITE = 0xFFF4F4F4, BLACK = 0xFF464646, BROWN = 0xFF9A6A35;      // black is lifted so that it shows on the dark display
    private static final String[] LEAF = {"....#....", "...###...", ".#.###.#.", "#########", ".#######.", "..#####..", ".#######.", "....#....", "....#...."};
    private static final String[] DAVID = {"....#....", "...#.#...", "#########", ".#.....#.", "..#...#..", ".#.....#.", "#########", "...#.#...", "....#...."};
    private static final String[] STAR = {"..#..", "#####", ".###.", ".#.#."};
    private static final String[] WHEEL = {".###.", "#...#", "#.#.#", "#...#", ".###."};
    private static final String[] BARS = {"#.#", "...", "#.#"};

    private Flags() {}

    /** Whether the dot lies in the round display. */
    static boolean inside(int x, int y) { return Math.hypot(x - MIDDLE, y - MIDDLE) <= MIDDLE + .4; }

    static boolean has(String country) { return colour(country, MIDDLE, MIDDLE, 0) != 0; }

    /** The colour of a dot, counted from the top left; a globe for a station without a country. */
    static int dot(String country, int x, int y) {
        int colour = colour(country, x, y, 0);
        return colour != 0 ? colour : globe(x, y);
    }

    private static int colour(String country, int x, int y, int none) {
        int dx = Math.abs(x - MIDDLE), dy = Math.abs(y - MIDDLE);
        switch (country) {
            case "India": return on(WHEEL, x - 6, y - 6) ? 0xFF1A2F9C : rows(y, 6, 11, 0xFFFF9933, WHITE, 0xFF138808);
            case "USA": return x < 9 && y < 9 ? x % 2 == 1 && y % 2 == 1 ? WHITE : 0xFF2C4FA3 : y % 2 == 0 ? 0xFFC8203A : WHITE;
            case "France": return rows(x, 6, 11, 0xFF1F55B5, WHITE, 0xFFEF4135);
            case "Italy": return rows(x, 6, 11, 0xFF008C45, WHITE, 0xFFCD212A);
            case "Peru": return rows(x, 6, 11, 0xFFD91023, WHITE, 0xFFD91023);
            case "Mexico": return dx + dy <= 2 && dy < 2 ? BROWN : rows(x, 6, 11, 0xFF006847, WHITE, 0xFFCE1126);
            case "Moldova": return dx <= 1 && dy <= 2 ? BROWN : rows(x, 6, 11, 0xFF1F4FB5, 0xFFFFD200, 0xFFCC092F);
            case "Germany": return rows(y, 6, 11, BLACK, 0xFFDD1010, 0xFFFFCE00);
            case "Russia": return rows(y, 6, 11, WHITE, 0xFF1F4FB5, 0xFFD52B1E);
            case "Netherlands": return rows(y, 6, 11, 0xFFC0202E, WHITE, 0xFF2B55A8);
            case "Austria": return rows(y, 6, 11, 0xFFED2939, WHITE, 0xFFED2939);
            case "Colombia": return rows(y, 8, 12, 0xFFFCD116, 0xFF1F4FB5, 0xFFCE1126);
            case "Spain": return x >= 4 && x <= 5 && dy <= 1 ? 0xFFAA151B : rows(y, 4, 13, 0xFFC8102E, 0xFFF1BF00, 0xFFC8102E);
            case "Ukraine": return y <= MIDDLE ? 0xFF1F68C7 : 0xFFFFD700;
            case "Poland": return y <= MIDDLE ? WHITE : 0xFFDC143C;
            case "Switzerland": return dx <= 1 && dy <= 4 || dy <= 1 && dx <= 4 ? WHITE : 0xFFDA291C;
            case "Japan": return Math.hypot(dx, dy) <= 4.6 ? 0xFFC8102E : WHITE;
            case "Korea": return korea(x, y);
            case "UK": return jack(x - MIDDLE, y - MIDDLE, 1);
            case "Norway": {
                int across = Math.min(Math.abs(x - 6), dy);
                return across <= 0 ? 0xFF24408E : across <= 2 ? across == 1 ? 0xFF24408E : WHITE : 0xFFC8102E;
            }
            case "Brazil":
                if (Math.hypot(dx, dy) <= 3.3) return y == MIDDLE ? WHITE : 0xFF2440A0;
                return dx + dy * 1.25 <= 7.6 ? 0xFFFEDF00 : 0xFF009739;
            case "Israel": return on(DAVID, x - 4, y - 4) || y == 2 || y == 14 ? 0xFF1F5FC8 : WHITE;
            case "Canada": return on(LEAF, x - 4, y - 4) || dx > 5 ? 0xFFD52B1E : WHITE;
            case "Chile": return y > MIDDLE ? 0xFFD52B1E : x >= MIDDLE ? WHITE : on(STAR, x - 2, y - 3) ? WHITE : 0xFF2450B0;
            case "Australia":
                if (x < 9 && y < 9) return jack(x - 4, y - 4, 0);
                return x == 4 && y == 12 || on(STAR, x - 2, y - 11) || x == 12 && (y == 3 || y == 13) || x == 10 && y == 7 || x == 15 && y == 6 ? WHITE : 0xFF2450B0;
            case "Fiji":
                if (x < 9 && y < 9) return jack(x - 4, y - 4, 0);
                if (x >= 10 && x <= 14 && y >= 6 && y <= 11 && !(y == 11 && (x == 10 || x == 14))) return y == 6 || x == 12 || y == 9 ? 0xFFCE1126 : WHITE;
                return 0xFF62B5E5;
            default: return none;
        }
    }

    /** Three stripes; the second and third begin at the given rows or columns. */
    private static int rows(int at, int second, int third, int one, int two, int three) { return at < second ? one : at < third ? two : three; }

    /** The Union Jack round its middle, with bars that are wide to each side. */
    private static int jack(int x, int y, int wide) {
        int cross = Math.min(Math.abs(x), Math.abs(y)), slant = Math.abs(Math.abs(x) - Math.abs(y));
        if (cross <= wide) return 0xFFC8102E;
        if (cross <= wide + 1) return WHITE;
        return slant == 0 ? wide > 0 ? 0xFFC8102E : WHITE : slant <= wide ? WHITE : 0xFF2450B0;
    }

    private static int korea(int x, int y) {
        int dx = x - MIDDLE, dy = y - MIDDLE;
        if (Math.hypot(dx, dy) <= 4.2) return dy < 0 && !(dx > 0 && dx < 4 && dy == -1) || dy == 0 && dx < 0 || dy == 1 && dx < -1 ? 0xFFCD2E3A : 0xFF1F55B5;
        for (int side = 0; side < 4; side++) if (on(BARS, x - (side % 2 == 0 ? 2 : 12), y - (side < 2 ? 2 : 12))) return 0xFF303030;
        return WHITE;
    }

    /** Lines of longitude and latitude on the dark display; 0 where no dot is lit. */
    private static int globe(int x, int y) {
        int dx = Math.abs(x - MIDDLE), dy = Math.abs(y - MIDDLE);
        double far = Math.hypot(dx, dy);
        return far > 7.5 ? 0 : far > 6.5 || dx == 0 || dy == 0 || far <= 7 && dx == Math.round(Math.sqrt(49 - dy * dy) / 2) ? WHITE : 0;
    }

    private static boolean on(String[] picture, int x, int y) { return y >= 0 && y < picture.length && x >= 0 && x < picture[y].length() && picture[y].charAt(x) == '#'; }
}
