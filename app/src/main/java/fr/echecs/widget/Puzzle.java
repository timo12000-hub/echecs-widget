package fr.echecs.widget;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** A Lichess puzzle: the game's moves lead to the position, the solution starts from there. */
final class Puzzle {
    static final String DAILY = "https://lichess.org/api/puzzle/daily";
    static final String NEXT = "https://lichess.org/api/puzzle/next";
    // The difficulty chosen in the app, as Lichess names it (relative to a 1500 rating when not signed in).
    static final String[] LEVELS = {"easiest", "easier", "normal", "harder", "hardest"};
    static final String[] LABELS = {"Très facile", "Facile", "Normal", "Difficile", "Très difficile"};

    // Puzzles from one opening, as Lichess names its opening families ("" is all of them).
    static final String[] OPENINGS = {"", "Italian_Game", "Ruy_Lopez", "Sicilian_Defense", "French_Defense", "Caro-Kann_Defense",
            "Scandinavian_Defense", "Scotch_Game", "Queens_Gambit_Declined", "Kings_Indian_Defense", "English_Opening"};
    static final String[] OPENING_LABELS = {"Toutes", "Partie italienne", "Partie espagnole", "Défense sicilienne", "Défense française", "Caro-Kann",
            "Défense scandinave", "Partie écossaise", "Gambit dame refusé", "Défense est-indienne", "Partie anglaise"};

    static String difficulty(android.content.Context c) {
        return c.getSharedPreferences("game", android.content.Context.MODE_PRIVATE).getString("difficulty", "normal");
    }

    static String opening(android.content.Context c) {
        return c.getSharedPreferences("game", android.content.Context.MODE_PRIVATE).getString("opening", "");
    }

    /** The plain daily puzzle fits only the default choices. */
    static boolean plain(android.content.Context c) { return difficulty(c).equals("normal") && opening(c).isEmpty(); }

    static String nextUrl(android.content.Context c) {
        String d = difficulty(c), o = opening(c), q = "";
        if (!o.isEmpty()) q += "&angle=" + o;
        if (!d.equals("normal")) q += "&difficulty=" + d;
        return q.isEmpty() ? NEXT : NEXT + "?" + q.substring(1);
    }

    int rating;
    String url;
    String fen;
    List<String> moves = new ArrayList<>();
    boolean mate;

    String key() { return url != null ? url : fen + moves; }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("rating", rating);
        if (url != null) o.put("url", url);
        o.put("fen", fen);
        o.put("moves", new JSONArray(moves));
        o.put("mate", mate);
        return o;
    }

    static Puzzle fromJson(JSONObject o) {
        Puzzle p = new Puzzle();
        p.rating = o.optInt("rating");
        p.url = o.has("url") ? o.optString("url") : null;
        p.fen = o.optString("fen");
        JSONArray m = o.optJSONArray("moves");
        if (m != null) for (int i = 0; i < m.length(); i++) p.moves.add(m.optString(i));
        p.mate = o.optBoolean("mate");
        return p;
    }

    static Puzzle fromLichess(JSONObject d) throws Exception {
        JSONObject game = d.optJSONObject("game"), pz = d.optJSONObject("puzzle");
        if (pz == null) throw new Exception("bad puzzle");
        List<String> g = Chess.sanList(game != null ? game.optString("pgn") : "");
        List<String> sol = new ArrayList<>();
        JSONArray sa = pz.optJSONArray("solution");
        if (sa != null) for (int i = 0; i < sa.length() && sol.size() < 16; i++) {
            String u = sa.optString(i);
            if (u.matches("^[a-h][1-8][a-h][1-8][qrbn]?$")) sol.add(u);
        }
        int ip = pz.has("initialPly") ? pz.optInt("initialPly") : Integer.MIN_VALUE;
        String id = pz.optString("id");
        int[] lens = ip == Integer.MIN_VALUE ? new int[]{g.size()} : new int[]{ip + 1, g.size(), ip};
        for (int len : lens) {
            if (len < 0 || len > g.size() || sol.isEmpty()) continue;
            Chess.Pos pos = Chess.fenPos(Chess.START);
            for (int i = 0; i < len && pos != null; i++) pos = Chess.go(pos, g.get(i));
            if (pos == null) continue;
            String fen = Chess.toFen(pos, len);
            if (Chess.play(fen, sol, sol.size()) != null) {
                Puzzle p = new Puzzle();
                p.rating = pz.optInt("rating");
                p.url = id.matches("^[A-Za-z0-9]{3,12}$") ? "https://lichess.org/training/" + id : null;
                p.fen = fen;
                p.moves = sol;
                JSONArray themes = pz.optJSONArray("themes");
                if (themes != null) for (int i = 0; i < themes.length(); i++) if (themes.optString(i).startsWith("mate")) p.mate = true;
                return p;
            }
        }
        throw new Exception("bad puzzle");
    }

    /** Lichess asked to wait (HTTP 429): no request before this time, as its rules ask (one minute). */
    static volatile long busyUntil = 0;

    static final class Busy extends Exception { Busy() { super("Lichess busy"); } }

    static boolean busy() { return System.currentTimeMillis() < busyUntil; }

    static Puzzle fetch(String address) throws Exception {
        if (busy()) throw new Busy();
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "EchecsWidget/1.0 (Android)");
            int code = c.getResponseCode();
            android.util.Log.i("EchecsTest", "FETCH " + address + " -> " + code);
            if (code == 429) { busyUntil = System.currentTimeMillis() + 65_000; throw new Busy(); }
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                for (int n; (n = in.read(chunk)) > 0; ) buf.write(chunk, 0, n);
                return fromLichess(new JSONObject(buf.toString(StandardCharsets.UTF_8.name())));
            }
        } finally {
            c.disconnect();
        }
    }
}
