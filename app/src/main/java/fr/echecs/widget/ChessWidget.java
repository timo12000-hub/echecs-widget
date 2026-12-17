package fr.echecs.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The home screen widget: the same layout, colors and moves as the Claude widget. */
public class ChessWidget extends AppWidgetProvider {
    static final String TAP = "fr.echecs.widget.TAP", HINT = "fr.echecs.widget.HINT", NEXT = "fr.echecs.widget.NEXT", RESET = "fr.echecs.widget.RESET";
    static final Object LOCK = new Object();
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final String TAG = "EchecsTest";
    static final int WIN = 0xFF3FA35B, LOSS = 0xFFD9534F;
    private static int[] CELL, PIECE, MARK;

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        renderAll(c);
        final PendingResult pr = goAsync();
        IO.execute(() -> { try { refresh(c); } finally { pr.finish(); } });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { render(c, m, id); }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (TAP.equals(a) || HINT.equals(a) || NEXT.equals(a) || RESET.equals(a)) act(c, i, a);
        else super.onReceive(c, i);
    }

    private void act(Context c, Intent i, String a) {
        boolean needFetch = false, low;
        synchronized (LOCK) {
            Game g = Game.load(c);
            switch (a) {
                case TAP:
                    // Solved: straight on to the next puzzle, from the ones kept ready.
                    if (g.tap(i.getIntExtra("sq", -1))) { if (g.advance()) g.msg = "solved"; else needFetch = true; }
                    break;
                case HINT: g.hint = !g.hint; g.sel = -1; break;
                case RESET: g.fresh(); break;
                case NEXT: g.markSkip(); if (!g.advance()) needFetch = true; break;
            }
            g.save(c);
            log(g);
            low = g.queue.size() < 2;
        }
        renderAll(c);
        if (!needFetch && !low) return;
        final boolean fetchNow = needFetch, solved = TAP.equals(a);
        final PendingResult pr = goAsync();
        IO.execute(() -> {
            try {
                if (fetchNow) {
                    try {
                        Puzzle q = Puzzle.fetch(Puzzle.nextUrl(c));
                        synchronized (LOCK) {
                            Game g = Game.load(c);
                            g.p = q; g.fresh();
                            if (solved) g.msg = "solved";
                            g.save(c); log(g);
                        }
                        renderAll(c);
                    } catch (Exception e) { Log.w(TAG, "next: " + e); busyNotice(c, e); }
                }
                topUp(c, 4);
            } finally { pr.finish(); }
        });
    }

    /** The daily puzzle, then puzzles kept ready, so the next one shows at once. */
    static void refresh(Context c) {
        // The daily puzzle has its own level and opening: it comes only with the default choices.
        if (Puzzle.plain(c)) try {
            Puzzle d = Puzzle.fetch(Puzzle.DAILY);
            synchronized (LOCK) {
                Game g = Game.load(c);
                g.error = false;
                if (!d.key().equals(g.daily)) {   // a new daily puzzle: now if nothing is in play, else next in line
                    g.daily = d.key();
                    if (g.p == null || g.done() || (g.step == 0 && g.misses == 0)) { g.p = d; g.fresh(); } else g.queue.add(0, d);
                }
                g.save(c); log(g);
            }
        } catch (Exception e) {
            Log.w(TAG, "daily: " + e);
            synchronized (LOCK) { Game g = Game.load(c); if (g.p == null) { g.error = true; g.save(c); } }
        }
        renderAll(c);
        topUp(c, 4);
    }

    static void topUp(Context c, int n) {
        for (int i = 0; i < n + 2; i++) {
            synchronized (LOCK) { if (Game.load(c).queue.size() >= n) break; }
            if (i > 0) try { Thread.sleep(800); } catch (InterruptedException ignored) { }   // spaced out, as Lichess asks
            try {
                Puzzle q = Puzzle.fetch(Puzzle.nextUrl(c));
                boolean shown = false;
                synchronized (LOCK) {
                    Game g = Game.load(c);
                    if (!g.has(q)) { g.queue.add(q); if (g.p == null) { g.advance(); g.error = false; shown = true; } g.save(c); }
                }
                if (shown) renderAll(c);
            } catch (Exception e) { Log.w(TAG, "topUp: " + e); break; }
        }
        synchronized (LOCK) { log(Game.load(c)); }
    }

    /** Lichess asked to wait: the widget says so, instead of doing nothing. */
    static void busyNotice(Context c, Exception e) {
        if (!(e instanceof Puzzle.Busy)) return;
        synchronized (LOCK) { Game g = Game.load(c); g.msg = "busy"; g.save(c); }
        renderAll(c);
    }

    /** A new difficulty or opening: the puzzles kept ready go, new ones come; an untouched puzzle in play is replaced at once. */
    static void setChoice(Context c, String key, String value) {
        c.getSharedPreferences("game", Context.MODE_PRIVATE).edit().putString(key, value).commit();
        IO.execute(() -> {
            synchronized (LOCK) { Game g = Game.load(c); g.queue.clear(); g.save(c); }
            try {
                Puzzle q = Puzzle.fetch(Puzzle.nextUrl(c));
                synchronized (LOCK) {
                    Game g = Game.load(c);
                    if (g.p == null || g.done() || (g.step == 0 && g.misses == 0)) { g.p = q; g.fresh(); g.error = false; } else g.queue.add(0, q);
                    g.save(c); log(g);
                }
                renderAll(c);
            } catch (Exception e) { Log.w(TAG, "choice: " + e); busyNotice(c, e); }
            topUp(c, 4);
        });
    }

    static void renderAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, ChessWidget.class))) render(c, m, id);
    }

    // ---------- Drawing ----------

    private static String count(int n, String one) { return n + " " + (n == 1 ? one : one + "s"); }

    private static String frMove(Puzzle p, int i) {
        Chess.Pos at = Chess.play(p.fen, p.moves, i);
        if (at == null) return "?";
        int[] m = Chess.uci(p.moves.get(i));
        return Chess.sanOf(at, m[0], m[1], (char) m[2]);
    }

    private static void ids(Context c) {
        if (CELL != null) return;
        int[] cell = new int[64], piece = new int[64], mark = new int[64];
        for (int i = 0; i < 64; i++) {
            cell[i] = c.getResources().getIdentifier("c" + i, "id", c.getPackageName());
            piece[i] = c.getResources().getIdentifier("p" + i, "id", c.getPackageName());
            mark[i] = c.getResources().getIdentifier("m" + i, "id", c.getPackageName());
        }
        PIECE = piece; MARK = mark; CELL = cell;
    }

    private static int pieceRes(char pc) {
        switch (pc) {
            case 'P': return R.drawable.pc_wp; case 'N': return R.drawable.pc_wn; case 'B': return R.drawable.pc_wb;
            case 'R': return R.drawable.pc_wr; case 'Q': return R.drawable.pc_wq; case 'K': return R.drawable.pc_wk;
            case 'p': return R.drawable.pc_bp; case 'n': return R.drawable.pc_bn; case 'b': return R.drawable.pc_bb;
            case 'r': return R.drawable.pc_br; case 'q': return R.drawable.pc_bq; default: return R.drawable.pc_bk;
        }
    }

    private static final String[] NAMES = {"K", "roi", "Q", "dame", "R", "tour", "B", "fou", "N", "cavalier", "P", "pion"};
    private static String nameOf(char pc) {
        for (int i = 0; i < NAMES.length; i += 2) if (NAMES[i].charAt(0) == Chess.up(pc)) return NAMES[i + 1];
        return "";
    }

    private static PendingIntent pi(Context c, String action, int sq) {
        Intent i = new Intent(c, ChessWidget.class).setAction(action).putExtra("sq", sq).setData(Uri.parse("echecs://" + action + "/" + sq));
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void text(RemoteViews rv, int id, String s, float sp) {
        if (s == null) { rv.setViewVisibility(id, View.GONE); return; }
        rv.setViewVisibility(id, View.VISIBLE);
        rv.setTextViewText(id, s);
        rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp);
    }

    private static void size(RemoteViews rv, int id, float w, float h) {
        if (w > 0) rv.setViewLayoutWidth(id, w, TypedValue.COMPLEX_UNIT_DIP);
        if (h > 0) rv.setViewLayoutHeight(id, h, TypedValue.COMPLEX_UNIT_DIP);
    }

    private static float histH(float w, int cols, float fs) { return (13 * 1.17f + 6) * fs + 4 + (float) Math.ceil(28.0 / cols) * (w / cols); }

    private static Bitmap histBitmap(Context c, List<Integer> res, float wDp, int cols) {
        float d = c.getResources().getDisplayMetrics().density;
        int rows = (28 + cols - 1) / cols;
        float cp = wDp / cols * d, gap = cp * 0.25f, s = cp - gap, r = s * 0.25f;
        Bitmap bm = Bitmap.createBitmap(Math.max(1, Math.round(wDp * d)), Math.max(1, Math.round(rows * cp)), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1.5f * d);
        ring.setColor(c.getColor(R.color.ink));
        for (int i = 0; i < 28; i++) {
            float x = (i % cols) * cp + gap / 2, y = (i / cols) * cp + gap / 2;
            fill.setColor(i < res.size() ? (res.get(i) == 1 ? WIN : LOSS) : c.getColor(R.color.empty));
            RectF box = new RectF(x, y, x + s, y + s);
            cv.drawRoundRect(box, r, r, fill);
            if (i == res.size()) cv.drawRoundRect(box, r, r, ring);   // the place of the puzzle in play
        }
        return bm;
    }

    private static String histLabel(float w, float fs) { return w >= 200 * fs ? "28 derniers problèmes" : w >= 135 * fs ? "Derniers problèmes" : "Bilan"; }

    static void render(Context c, AppWidgetManager m, int id) {
        ids(c);
        Game g;
        synchronized (LOCK) { g = Game.load(c); }
        Bundle o = m.getAppWidgetOptions(id);
        float W = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), H = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (W <= 0) W = 250;
        if (H <= 0) H = 250;
        float fs = Math.max(1f, Math.min(1.5f, c.getResources().getConfiguration().fontScale));
        String f = W < 250 ? (H < 280 ? "small" : "tall") : (H < 280 ? "wide" : "large");
        float E = W < 150 || H < 130 ? 16 : 20, IW = W - 2 * E, IH = H - 2 * E;

        Puzzle p = g.p;
        int n = p != null ? p.moves.size() : 0, k = Math.min(g.step, n), N = (n + 1) / 2;
        boolean done = p != null && k >= n, live = p != null && !done;
        Chess.Pos view = p != null ? Chess.play(p.fen, p.moves, k) : null;
        if (view == null) view = Chess.fenPos(Chess.START);
        Chess.Pos first = p != null ? Chess.fenPos(p.fen) : null;
        char solver = first != null ? first.side : 'w';
        boolean flip = solver == 'b';
        int[] sol = p != null && !done ? Chess.uci(p.moves.get(k)) : null;
        String who = p == null ? (g.error ? "Indisponible" : "Un instant") : done ? "Résolu" : solver == 'w' ? "Aux blancs" : "Aux noirs";
        String goal = p == null ? "Problème du jour" : p.mate ? "Mat en " + N : "En " + count(N, "coup");
        String sub = p == null ? goal : done ? (g.misses > 0 ? count(g.misses, "erreur") : "Sans erreur")
                : "miss".equals(g.msg) ? "Non, réessaie" : "ok".equals(g.msg) && k > 0 ? "Puis " + frMove(p, k - 1)
                : "solved".equals(g.msg) ? "Bravo ! " + goal : "busy".equals(g.msg) ? "Lichess est occupé, réessaie dans 1 min" : goal;
        String title = (p != null && p.rating > 0 ? "Niveau " + p.rating : "Échecs") + (g.solved > 0 ? " · " + count(g.solved, "résolu") : "");
        List<Integer> targets = live && g.sel >= 0 ? Chess.movesFrom(view, g.sel) : new ArrayList<>();

        boolean side = f.equals("wide");
        RemoteViews rv = new RemoteViews(c.getPackageName(), side ? R.layout.widget_side : R.layout.widget_stack);
        int pad = Math.round(E * c.getResources().getDisplayMetrics().density);
        rv.setViewPadding(R.id.root, pad, pad, pad, pad);

        // The board: each square its own view, so the tap lands on the square itself.
        for (int r = 0; r < 8; r++) for (int cc = 0; cc < 8; cc++) {
            int disp = r * 8 + cc, i = flip ? 63 - disp : disp;
            char pc = view.b[i];
            boolean odd = ((r + cc) & 1) == 1, aim = targets.contains(i);
            int bg = (live && i == g.sel) || (g.hint && sol != null && i == sol[0]) ? (odd ? R.color.sel_dark : R.color.sel_light)
                    : view.lastFrom >= 0 && (i == view.lastFrom || i == view.lastTo) ? (odd ? R.color.last_dark : R.color.last_light)
                    : odd ? R.color.sq_dark : R.color.sq_light;
            rv.setInt(CELL[disp], "setBackgroundResource", bg);
            if (pc != '.') { rv.setViewVisibility(PIECE[disp], View.VISIBLE); rv.setImageViewResource(PIECE[disp], pieceRes(pc)); }
            else rv.setViewVisibility(PIECE[disp], View.GONE);
            rv.setViewVisibility(MARK[disp], aim ? View.VISIBLE : View.GONE);
            if (aim) rv.setImageViewResource(MARK[disp], pc != '.' ? R.drawable.mark_ring : R.drawable.mark_dot);
            if (live) {
                rv.setOnClickPendingIntent(CELL[disp], pi(c, TAP, i));
                rv.setContentDescription(CELL[disp], Chess.sqName(i) + (pc != '.' ? ", " + nameOf(pc) + (Chess.colorOf(pc) == 'w' ? " blanc" : " noir") : "")
                        + (i == g.sel ? ", choisi" : aim ? ", possible" : ""));
            } else if (done) {
                rv.setOnClickPendingIntent(CELL[disp], pi(c, NEXT, -1));
                rv.setContentDescription(CELL[disp], "Autre problème");
            }
        }

        // The controls: the hint (solved: replay) and the next puzzle.
        String mainText = done || p == null ? "Rejouer" : g.hint ? "Masquer" : "Indice";
        PendingIntent mainPi = pi(c, done || p == null ? RESET : HINT, -1), nextPi = pi(c, NEXT, -1);
        rv.setTextViewText(R.id.pill_main, mainText);
        rv.setTextViewText(R.id.pill_main2, mainText);
        rv.setOnClickPendingIntent(R.id.pill_main, mainPi);
        rv.setOnClickPendingIntent(R.id.pill_main2, mainPi);
        rv.setOnClickPendingIntent(R.id.disc_next, nextPi);
        rv.setOnClickPendingIntent(R.id.pill_next, nextPi);

        if (f.equals("small")) {
            String top = "miss".equals(g.msg) ? "Raté" : "busy".equals(g.msg) ? "Patiente" : "solved".equals(g.msg) ? "Bravo" : "ok".equals(g.msg) && !done && k > 0 ? frMove(p, k - 1)
                    : p == null ? (g.error ? "Erreur" : "Attends") : done ? "Résolu" : solver == 'w' ? "Blancs" : "Noirs";
            float bs = Math.max(40, Math.min(IW, IH - 56));
            text(rv, R.id.title, null, 15);
            text(rv, R.id.who, top, 17);
            text(rv, R.id.sub, null, 15);
            rv.setViewVisibility(R.id.head_disc, View.VISIBLE);
            rv.setInt(R.id.head_disc, "setBackgroundResource", done ? R.drawable.disc_accent : R.drawable.disc_box);
            rv.setImageViewResource(R.id.head_disc_icon, done ? R.drawable.ic_replay : R.drawable.ic_arrow_right);
            rv.setOnClickPendingIntent(R.id.head_disc, done ? pi(c, RESET, -1) : nextPi);
            rv.setContentDescription(R.id.head_disc, done ? "Rejouer" : "Autre problème");
            size(rv, R.id.board_frame, bs, bs);
            rv.setInt(R.id.board_row, "setGravity", Gravity.CENTER_HORIZONTAL);
            rv.setViewVisibility(R.id.hist_side, View.GONE);
            rv.setViewVisibility(R.id.hist_below, View.GONE);
            rv.setViewVisibility(R.id.controls_row, View.GONE);
            rv.setViewVisibility(R.id.controls_col, View.GONE);
        } else if (side) {
            rv.setViewVisibility(R.id.controls_col, View.GONE);
            rv.setViewVisibility(R.id.controls_row, View.VISIBLE);
            if (H < 160) {   // a flat wide cell: one row, the board and the main controls
                size(rv, R.id.board_frame, IH, IH);
                text(rv, R.id.title, null, 15);
                text(rv, R.id.who, null, 20);
                text(rv, R.id.sub, sub, 13);
                rv.setViewVisibility(R.id.spacer, View.GONE);
                rv.setInt(R.id.side_col, "setGravity", Gravity.CENTER_VERTICAL);
            } else {
                float bs = Math.min(IH, IW - 16 - 140);
                size(rv, R.id.board_frame, bs, bs);
                text(rv, R.id.title, IH >= 150 ? title : null, 15);
                text(rv, R.id.who, who, 20);
                text(rv, R.id.sub, sub, 15);
            }
        } else {   // tall and large
            float high = f.equals("large") ? 44 : 40;
            boolean showTitle = IW >= 200 && (!f.equals("large") || IH >= 400);
            float headH = ((showTitle ? 24 : 0) + 30 + 26) * fs, foot = (IW >= 150 * fs ? high : 2 * high + 8) + 8;
            float avail = IH - headH - 12 - 12 - foot;
            text(rv, R.id.title, showTitle ? title : null, 15);
            text(rv, R.id.who, who, 20);
            text(rv, R.id.sub, sub, 15);
            rv.setViewVisibility(R.id.head_disc, View.GONE);
            if (IW - avail - 16 >= 72) {   // side by side: the board, the history beside it
                float bs = Math.max(48, Math.min(avail, IW - 16 - 72)), sw = IW - 16 - bs;
                int cols = 0;
                for (int cand : new int[]{4, 7, 14}) if (histH(sw, cand, fs) <= bs) { cols = cand; break; }
                size(rv, R.id.board_frame, bs, bs);
                rv.setInt(R.id.board_row, "setGravity", Gravity.START);
                rv.setViewVisibility(R.id.hist_below, View.GONE);
                if (cols > 0) {
                    rv.setViewVisibility(R.id.hist_side, View.VISIBLE);
                    rv.setTextViewText(R.id.hist_side_label, histLabel(sw, fs));
                    rv.setImageViewBitmap(R.id.hist_side_img, histBitmap(c, g.results, sw, cols));
                } else rv.setViewVisibility(R.id.hist_side, View.GONE);
            } else {
                int cols = 14;
                for (int cand : new int[]{4, 7, 14}) if (avail - histH(IW, cand, fs) - 12 >= IW) { cols = cand; break; }
                float bs = Math.min(IW, avail - histH(IW, cols, fs) - 12);
                if (bs < Math.min(Math.min(IW, avail), 256) - 1) { cols = 0; bs = Math.max(48, Math.min(IW, avail)); }   // the board first: big enough squares to tap
                size(rv, R.id.board_frame, bs, bs);
                rv.setInt(R.id.board_row, "setGravity", Gravity.CENTER_HORIZONTAL);
                rv.setViewVisibility(R.id.hist_side, View.GONE);
                if (cols > 0) {
                    rv.setViewVisibility(R.id.hist_below, View.VISIBLE);
                    rv.setTextViewText(R.id.hist_below_label, histLabel(IW, fs));
                    rv.setImageViewBitmap(R.id.hist_below_img, histBitmap(c, g.results, IW, cols));
                } else rv.setViewVisibility(R.id.hist_below, View.GONE);
            }
            boolean row = IW >= 150 * fs;
            rv.setViewVisibility(R.id.controls_row, row ? View.VISIBLE : View.GONE);
            rv.setViewVisibility(R.id.controls_col, row ? View.GONE : View.VISIBLE);
            size(rv, R.id.pill_main, 0, high);
            size(rv, R.id.disc_next, high, high);
            size(rv, R.id.pill_main2, 0, high);
            size(rv, R.id.pill_next, 0, high);
        }
        m.updateAppWidget(id, rv);
    }

    /** One line per change, read by the emulator test. */
    static void log(Game g) {
        StringBuilder s = new StringBuilder("STATE");
        Puzzle p = g.p;
        s.append(" url=").append(p != null ? p.url : "none").append(" rating=").append(p != null ? p.rating : 0).append(" step=").append(g.step).append(" sel=").append(g.sel)
                .append(" misses=").append(g.misses).append(" msg=").append(g.msg).append(" hint=").append(g.hint)
                .append(" solved=").append(g.solved).append(" queue=").append(g.queue.size()).append(" results=");
        for (int r : g.results) s.append(r);
        if (p != null && !g.done()) {
            Chess.Pos at = Chess.play(p.fen, p.moves, g.step);
            int[] sol = Chess.uci(p.moves.get(g.step));
            s.append(" flip=").append(Chess.fenPos(p.fen).side == 'b').append(" sol=").append(sol[0]).append(',').append(sol[1]);
            if (at != null) outer:
                for (int a = 0; a < 64; a++) {
                    if (at.b[a] == '.' || Chess.colorOf(at.b[a]) != at.side) continue;
                    for (int z : Chess.movesFrom(at, a))
                        if ((a != sol[0] || z != sol[1]) && Chess.reachers(at, z).size() == 1) { s.append(" alt=").append(a).append(',').append(z); break outer; }
                }
        }
        Log.i(TAG, s.toString());
    }
}
