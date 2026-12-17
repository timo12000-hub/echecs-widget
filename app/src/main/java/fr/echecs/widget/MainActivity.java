package fr.echecs.widget;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A short page to add the widget; where the system allows it (tests), it also shows the widget itself. */
public class MainActivity extends Activity {
    private AppWidgetHost host;

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, ChessWidget.class);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.ground));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(24), dp(24), dp(24));
        scroll.addView(col);

        TextView title = new TextView(this);
        title.setText(R.string.widget_name);
        title.setTextSize(24);
        title.setTextColor(getColor(R.color.ink));
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        col.addView(title);

        TextView text = new TextView(this);
        text.setText("Un problème d'échecs Lichess sur ton écran d'accueil : touche une pièce puis sa case. "
                + "Pour l'ajouter : appui long sur l'écran d'accueil, Widgets, Échecs.");
        text.setTextSize(16);
        text.setTextColor(getColor(R.color.soft));
        text.setPadding(0, dp(8), 0, dp(16));
        col.addView(text);

        if (mgr.isRequestPinAppWidgetSupported()) {
            Button add = new Button(this);
            add.setText("Ajouter à l'écran d'accueil");
            add.setOnClickListener(v -> mgr.requestPinAppWidget(provider, null, null));
            col.addView(add);
        }

        // The puzzles to come: their difficulty and their opening, side by side.
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setPadding(0, dp(16), 0, 0);
        addChoice(choices, "Difficulté", "difficulty", Puzzle.LEVELS, Puzzle.LABELS, Puzzle.difficulty(this));
        addChoice(choices, "Ouverture", "opening", Puzzle.OPENINGS, Puzzle.OPENING_LABELS, Puzzle.opening(this));
        col.addView(choices);

        // The widget itself, when the system lets this app show it (granted in the emulator test).
        host = new AppWidgetHost(getApplicationContext(), 4242);
        addHosted(col, mgr, provider, "big", 340, 420);
        addHosted(col, mgr, provider, "small", 180, 200);
        setContentView(scroll);

        // Load the puzzles now.
        int[] ids = mgr.getAppWidgetIds(provider);
        if (ids.length > 0)
            sendBroadcast(new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
    }

    private void addChoice(LinearLayout row, String title, String key, String[] values, String[] labels, String current) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(16);
        label.setTextColor(getColor(R.color.ink));
        label.setTypeface(label.getTypeface(), android.graphics.Typeface.BOLD);
        box.addView(label);
        Spinner pick = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pick.setAdapter(adapter);
        pick.setSelection(Math.max(0, java.util.Arrays.asList(values).indexOf(current)));
        pick.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, android.view.View v, int pos, long id) {
                String now = getSharedPreferences("game", MODE_PRIVATE).getString(key, values[key.equals("difficulty") ? 2 : 0]);
                if (!values[pos].equals(now)) ChessWidget.setChoice(getApplicationContext(), key, values[pos]);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(pick, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        row.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    }

    private void addHosted(LinearLayout col, AppWidgetManager mgr, ComponentName provider, String key, int w, int h) {
        SharedPreferences prefs = getSharedPreferences("host", MODE_PRIVATE);
        int id = prefs.getInt(key, -1);
        if (id == -1 || mgr.getAppWidgetInfo(id) == null) {
            id = host.allocateAppWidgetId();
            if (!mgr.bindAppWidgetIdIfAllowed(id, provider)) { host.deleteAppWidgetId(id); return; }
            prefs.edit().putInt(key, id).apply();
        }
        Bundle opts = new Bundle();
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w);
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w);
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h);
        mgr.updateAppWidgetOptions(id, opts);
        AppWidgetProviderInfo info = mgr.getAppWidgetInfo(id);
        AppWidgetHostView view = host.createView(getApplicationContext(), id, info);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(w), dp(h));
        lp.topMargin = dp(24);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(view, lp);
        ChessWidget.render(this, mgr, id);
    }

    @Override protected void onStart() { super.onStart(); host.startListening(); }
    @Override protected void onStop() { super.onStop(); host.stopListening(); }
}
