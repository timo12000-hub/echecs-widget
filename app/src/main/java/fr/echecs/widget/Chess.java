package fr.echecs.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chess rules, as in the Claude widget. Squares 0 to 63, 0 is a8. Upper case: white. '.' is empty. */
final class Chess {
    static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    static final String FILES = "abcdefgh";

    static final class Pos {
        final char[] b; final char side; final int ep;
        int lastFrom = -1, lastTo = -1;
        Pos(char[] b, char side, int ep) { this.b = b; this.side = side; this.ep = ep; }
    }

    static char colorOf(char pc) { return pc == '.' ? 0 : (Character.isUpperCase(pc) ? 'w' : 'b'); }
    static char up(char c) { return Character.toUpperCase(c); }
    static String sqName(int i) { return "" + FILES.charAt(i & 7) + (8 - (i >> 3)); }
    static int sqAt(String t) { return (8 - (t.charAt(1) - '0')) * 8 + (t.charAt(0) - 'a'); }
    static int indexOf(char[] b, char c) { for (int i = 0; i < 64; i++) if (b[i] == c) return i; return -1; }

    static Pos fenPos(String fen) {
        String[] f = fen.trim().split("\\s+");
        char[] b = new char[64];
        int n = 0;
        for (char ch : f[0].replace("/", "").toCharArray()) {
            if (Character.isDigit(ch)) { for (int i = 0; i < ch - '0'; i++) { if (n < 64) b[n] = '.'; n++; } }
            else { if (n < 64) b[n] = ch; n++; }
        }
        if (n != 64) return null;
        int ep = f.length > 3 && f[3].matches("[a-h][36]") ? sqAt(f[3]) : -1;
        return new Pos(b, f.length > 1 && f[1].equals("b") ? 'b' : 'w', ep);
    }

    static String toFen(Pos pos, int plies) {
        StringBuilder out = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int gap = 0;
            for (int c = 0; c < 8; c++) {
                char pc = pos.b[r * 8 + c];
                if (pc != '.') { if (gap > 0) out.append(gap); out.append(pc); gap = 0; } else gap++;
            }
            if (gap > 0) out.append(gap);
            if (r < 7) out.append('/');
        }
        return out + " " + pos.side + " - " + (pos.ep >= 0 ? sqName(pos.ep) : "-") + " 0 " + (1 + plies / 2);
    }

    private static boolean clear(char[] b, int ar, int ac, int zr, int zc) {
        int sr = Integer.signum(zr - ar), sc = Integer.signum(zc - ac);
        for (int r = ar + sr, c = ac + sc; r != zr || c != zc; r += sr, c += sc) if (b[r * 8 + c] != '.') return false;
        return true;
    }

    static boolean reach(char[] b, int a, int z, char pc, boolean attack) {
        char t = up(pc);
        int ar = a >> 3, ac = a & 7, zr = z >> 3, zc = z & 7, dr = zr - ar, dc = zc - ac;
        if (a == z || (b[z] != '.' && colorOf(b[z]) == colorOf(pc))) return false;
        switch (t) {
            case 'N': return Math.abs(dr * dc) == 2;
            case 'K': return Math.max(Math.abs(dr), Math.abs(dc)) == 1;
            case 'R': return (dr == 0 || dc == 0) && clear(b, ar, ac, zr, zc);
            case 'B': return Math.abs(dr) == Math.abs(dc) && clear(b, ar, ac, zr, zc);
            case 'Q': return (dr == 0 || dc == 0 || Math.abs(dr) == Math.abs(dc)) && clear(b, ar, ac, zr, zc);
            default: return attack && dr == (colorOf(pc) == 'w' ? -1 : 1) && Math.abs(dc) == 1;
        }
    }

    static boolean attacked(char[] b, int sq, char by) {
        for (int i = 0; i < 64; i++) if (b[i] != '.' && colorOf(b[i]) == by && reach(b, i, sq, b[i], true)) return true;
        return false;
    }

    static Pos makeMove(Pos pos, int from, int to, char promo) {
        char[] b = pos.b.clone();
        char pc = b[from], me = pos.side, t = up(pc);
        int dir = me == 'w' ? -1 : 1;
        if (t == 'P' && to == pos.ep && b[to] == '.' && (from & 7) != (to & 7)) b[to - 8 * dir] = '.';
        if (t == 'K' && Math.abs((to & 7) - (from & 7)) == 2) {
            int row = from - (from & 7);
            boolean lng = (to & 7) < 4;
            b[row + (lng ? 3 : 5)] = b[row + (lng ? 0 : 7)];
            b[row + (lng ? 0 : 7)] = '.';
        }
        b[to] = t == 'P' && (to >> 3) % 7 == 0 ? (me == 'w' ? promo : Character.toLowerCase(promo)) : pc;
        b[from] = '.';
        Pos n = new Pos(b, me == 'w' ? 'b' : 'w', t == 'P' && Math.abs((to >> 3) - (from >> 3)) == 2 ? from + 8 * dir : -1);
        n.lastFrom = from; n.lastTo = to;
        return n;
    }

    static boolean canMove(Pos pos, int a, int z) {
        char[] b = pos.b;
        char pc = b[a], me = pos.side;
        if (pc == '.' || colorOf(pc) != me || a == z || (b[z] != '.' && colorOf(b[z]) == me)) return false;
        char t = up(pc), them = me == 'w' ? 'b' : 'w';
        int dir = me == 'w' ? -1 : 1, dr = (z >> 3) - (a >> 3), dc = (z & 7) - (a & 7);
        if (t == 'P') {
            if (Math.abs(dc) == 1 && dr == dir) return b[z] != '.' || z == pos.ep;
            return dc == 0 && b[z] == '.' && (dr == dir || (dr == 2 * dir && (a >> 3) == (me == 'w' ? 6 : 1) && b[a + 8 * dir] == '.'));
        }
        if (t == 'K' && dr == 0 && Math.abs(dc) == 2 && (a & 7) == 4 && (a >> 3) == (me == 'w' ? 7 : 0)) {
            int row = a - 4, rook = row + (dc > 0 ? 7 : 0);
            int[] between = dc > 0 ? new int[]{5, 6} : new int[]{1, 2, 3};
            if (b[rook] != (me == 'w' ? 'R' : 'r')) return false;
            for (int c : between) if (b[row + c] != '.') return false;
            return !attacked(b, a, them) && !attacked(b, a + Integer.signum(dc), them);
        }
        return reach(b, a, z, pc, false);
    }

    static boolean legal(Pos pos, int a, int z) {
        if (!canMove(pos, a, z)) return false;
        Pos nxt = makeMove(pos, a, z, 'Q');
        int k = indexOf(nxt.b, pos.side == 'w' ? 'K' : 'k');
        return k < 0 || !attacked(nxt.b, k, nxt.side);
    }

    /** The moves of one piece. */
    static List<Integer> movesFrom(Pos pos, int a) {
        List<Integer> out = new ArrayList<>();
        for (int z = 0; z < 64; z++) if (legal(pos, a, z)) out.add(z);
        return out;
    }

    /** The pieces of the side to move that reach one square. */
    static List<Integer> reachers(Pos pos, int z) {
        List<Integer> out = new ArrayList<>();
        for (int a = 0; a < 64; a++) if (pos.b[a] != '.' && colorOf(pos.b[a]) == pos.side && legal(pos, a, z)) out.add(a);
        return out;
    }

    static boolean hasMove(Pos pos) {
        for (int a = 0; a < 64; a++)
            if (pos.b[a] != '.' && colorOf(pos.b[a]) == pos.side)
                for (int z = 0; z < 64; z++) if (legal(pos, a, z)) return true;
        return false;
    }

    private static final Pattern SAN = Pattern.compile("^([KQRBN])?([a-h])?([1-8])?(x)?([a-h])([1-8])=?([QRBN])?$");

    static Pos go(Pos pos, String san) {
        String s = san.replaceAll("[+#!?]", "");
        int home = pos.side == 'w' ? 56 : 0;
        if (s.matches("^(O-O|0-0)(-O|-0)?$"))
            return up(pos.b[home + 4]) == 'K' ? makeMove(pos, home + 4, home + (s.length() > 3 ? 2 : 6), 'Q') : null;
        Matcher m = SAN.matcher(s);
        if (!m.matches()) return null;
        char type = m.group(1) != null ? m.group(1).charAt(0) : 'P';
        char pc = pos.side == 'w' ? type : Character.toLowerCase(type);
        int to = (8 - (m.group(6).charAt(0) - '0')) * 8 + (m.group(5).charAt(0) - 'a');
        int fc = m.group(2) != null ? m.group(2).charAt(0) - 'a' : -1;
        int fr = m.group(3) != null ? 8 - (m.group(3).charAt(0) - '0') : -1;
        int first = -1, from = -1;
        for (int i = 0; i < 64; i++) {
            if (pos.b[i] == pc && (fc < 0 || (i & 7) == fc) && (fr < 0 || (i >> 3) == fr) && canMove(pos, i, to)) {
                if (first < 0) first = i;
                if (from < 0 && legal(pos, i, to)) from = i;
            }
        }
        if (from < 0) from = first;
        if (from < 0) return null;
        return makeMove(pos, from, to, m.group(7) != null ? m.group(7).charAt(0) : 'Q');
    }

    /** A move in UCI ("e2e4"): from, to, promotion piece. */
    static int[] uci(String u) {
        return new int[]{sqAt(u.substring(0, 2)), sqAt(u.substring(2, 4)), u.length() > 4 ? up(u.charAt(4)) : 'Q'};
    }

    /** The position after k moves of the solution, each one legal; null if one is not. */
    static Pos play(String fen, List<String> moves, int k) {
        Pos pos = fenPos(fen);
        if (pos == null) return null;
        for (int i = 0; i < k; i++) {
            int[] m = uci(moves.get(i));
            if (!legal(pos, m[0], m[1])) return null;
            pos = makeMove(pos, m[0], m[1], (char) m[2]);
        }
        return pos;
    }

    private static String fr(char t) {
        switch (t) { case 'K': return "R"; case 'Q': return "D"; case 'R': return "T"; case 'B': return "F"; case 'N': return "C"; default: return ""; }
    }

    /** A move in French notation. */
    static String sanOf(Pos pos, int from, int to, char promo) {
        char pc = pos.b[from], t = up(pc);
        Pos nxt = makeMove(pos, from, to, promo);
        boolean cap = pos.b[to] != '.' || (t == 'P' && (from & 7) != (to & 7));
        String s;
        if (t == 'K' && Math.abs((to & 7) - (from & 7)) == 2) s = (to & 7) > 4 ? "O-O" : "O-O-O";
        else if (t == 'P') s = (cap ? FILES.charAt(from & 7) + "x" : "") + sqName(to) + ((to >> 3) % 7 == 0 ? "=" + fr(promo) : "");
        else {
            List<Integer> twins = new ArrayList<>();
            for (int f : reachers(pos, to)) if (f != from && pos.b[f] == pc) twins.add(f);
            boolean sameFile = false;
            for (int f : twins) if ((f & 7) == (from & 7)) sameFile = true;
            s = fr(t) + (twins.isEmpty() ? "" : sameFile ? String.valueOf(8 - (from >> 3)) : String.valueOf(FILES.charAt(from & 7))) + (cap ? "x" : "") + sqName(to);
        }
        int k = indexOf(nxt.b, nxt.side == 'w' ? 'K' : 'k');
        boolean check = k >= 0 && attacked(nxt.b, k, pos.side);
        return s + (check ? (hasMove(nxt) ? "+" : "#") : "");
    }

    static List<String> sanList(String pgn) {
        List<String> out = new ArrayList<>();
        String clean = (pgn == null ? "" : pgn).replaceAll("\\{[^}]*\\}", " ").replaceAll("\\([^)]*\\)", " ");
        for (String t : clean.split("\\s+")) {
            String m = t.replaceAll("^\\d+\\.+", "");
            if (!m.isEmpty() && !m.matches("^(1-0|0-1|1/2-1/2|\\*)$")) out.add(m);
        }
        return out;
    }
}
