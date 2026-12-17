package fr.echecs.widget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The widget's state and its moves, as in the Claude widget. */
final class Game {
    Puzzle p;
    String daily;
    int step, solved, sel = -1, misses;
    String msg;
    boolean hint, error;
    List<Integer> results = new ArrayList<>();   // the last 28 puzzles: 1 solved with no error, 0 failed
    List<Puzzle> queue = new ArrayList<>();       // puzzles kept ready

    void fresh() { step = 0; sel = -1; misses = 0; msg = null; hint = false; }

    boolean done() { return p != null && step >= p.moves.size(); }

    void addResult(int r) {
        results.add(r);
        while (results.size() > 28) results.remove(0);
    }

    /** A tried move: the right one plays, with the answer of the other side; a wrong one counts as a miss. */
    void tryMove(int from, int to) {
        if (p == null || step >= p.moves.size()) return;
        int[] sol = Chess.uci(p.moves.get(step));
        sel = -1;
        if (from != sol[0] || to != sol[1]) { misses++; msg = "miss"; return; }
        step++; hint = false; msg = "ok";
        if (step < p.moves.size()) step++;
        if (step >= p.moves.size()) { msg = "done"; addResult(misses > 0 ? 0 : 1); solved++; }
    }

    /** A tap on a square. True when it solves the puzzle. */
    boolean tap(int sq) {
        Chess.Pos at = p != null ? Chess.play(p.fen, p.moves, step) : null;
        if (at == null || sq < 0 || sq > 63 || done()) return false;
        msg = null;
        if (sel == sq) sel = -1;
        else if (Chess.colorOf(at.b[sq]) == at.side) sel = sq;
        else if (sel >= 0 && Chess.legal(at, sel, sq)) tryMove(sel, sq);
        else {   // one tap is enough when a single piece of yours can go there
            List<Integer> only = Chess.reachers(at, sq);
            if (only.size() == 1) tryMove(only.get(0), sq); else sel = -1;
        }
        return "done".equals(msg);
    }

    /** The next puzzle from those kept ready. False when none is ready. */
    boolean advance() {
        if (queue.isEmpty()) return false;
        p = queue.remove(0);
        fresh();
        return true;
    }

    /** Left unsolved after a try: a failure. */
    void markSkip() {
        if (p != null && step < p.moves.size() && (step > 0 || misses > 0)) addResult(0);
    }

    boolean has(Puzzle q) {
        if (p != null && p.key().equals(q.key())) return true;
        for (Puzzle x : queue) if (x.key().equals(q.key())) return true;
        return false;
    }

    // Saved as JSON in the app's preferences.
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("game", Context.MODE_PRIVATE); }

    static Game load(Context c) {
        Game g = new Game();
        try {
            JSONObject o = new JSONObject(prefs(c).getString("state", "{}"));
            if (o.has("p")) g.p = Puzzle.fromJson(o.getJSONObject("p"));
            g.daily = o.has("daily") ? o.optString("daily") : null;
            g.step = o.optInt("step"); g.solved = o.optInt("solved"); g.sel = o.optInt("sel", -1); g.misses = o.optInt("misses");
            g.msg = o.has("msg") ? o.optString("msg") : null;
            g.hint = o.optBoolean("hint"); g.error = o.optBoolean("error");
            JSONArray r = o.optJSONArray("results");
            if (r != null) for (int i = 0; i < r.length(); i++) g.results.add(r.optInt(i));
            JSONArray q = o.optJSONArray("queue");
            if (q != null) for (int i = 0; i < q.length(); i++) g.queue.add(Puzzle.fromJson(q.getJSONObject(i)));
        } catch (Exception ignored) { }
        return g;
    }

    void save(Context c) {
        try {
            JSONObject o = new JSONObject();
            if (p != null) o.put("p", p.toJson());
            if (daily != null) o.put("daily", daily);
            o.put("step", step); o.put("solved", solved); o.put("sel", sel); o.put("misses", misses);
            if (msg != null) o.put("msg", msg);
            o.put("hint", hint); o.put("error", error);
            o.put("results", new JSONArray(results));
            JSONArray q = new JSONArray();
            for (Puzzle x : queue) q.put(x.toJson());
            o.put("queue", q);
            prefs(c).edit().putString("state", o.toString()).commit();
        } catch (Exception ignored) { }
    }
}
