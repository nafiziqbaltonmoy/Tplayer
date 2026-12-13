package com.tplayer.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int ACCENT = Color.rgb(255, 77, 109);
    private static final String[] TABS = {"Trending", "Search", "Downloads", "Phone"};
    private static final String[] GENRES = {"All genres", "Pop", "Hip-Hop/Rap", "Electronic",
            "Rock", "Lo-Fi", "R&B/Soul", "House", "Acoustic", "Classical"};
    // Static so a download keeps its "busy" mark if the screen is recreated.
    private static final ExecutorService NET = Executors.newFixedThreadPool(4);
    private static final Set<String> BUSY = new HashSet<>();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> images = new LruCache<>(150);
    private final List<Track> shown = new ArrayList<>();
    private final Set<String> saved = new HashSet<>();
    private final Button[] tabButtons = new Button[TABS.length];
    private int tab, request;
    private boolean dragging;

    private EditText searchBox;
    private Spinner genre;
    private TextView status, nowPlaying;
    private SeekBar seek;
    private ImageButton playButton;
    private BaseAdapter adapter;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            PlayerService s = PlayerService.running;
            Track t = s == null ? null : s.current();
            nowPlaying.setText(t == null ? "Nothing playing" : t.title + "  •  " + t.artist);
            playButton.setImageResource(s != null && s.playing()
                    ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
            if (!dragging) {
                seek.setMax(s == null ? 0 : s.duration());
                seek.setProgress(s == null ? 0 : s.position());
            }
            ui.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fx.init(this);
        LinearLayout root = column();
        root.setFitsSystemWindows(true);

        LinearLayout header = row();
        TextView name = text("Tplayer", 22, Color.WHITE);
        header.addView(name, weighted());
        Button eq = new Button(this);
        eq.setText("Equalizer");
        eq.setOnClickListener(v -> startActivity(new Intent(this, EqualizerActivity.class)));
        header.addView(eq);
        root.addView(header);

        LinearLayout tabs = row();
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            Button t = new Button(this, null, android.R.attr.borderlessButtonStyle);
            t.setText(TABS[i]);
            t.setAllCaps(false);
            t.setOnClickListener(v -> open(n));
            tabButtons[i] = t;
            tabs.addView(t, weighted());
        }
        root.addView(tabs);

        searchBox = new EditText(this);
        searchBox.setHint("Song or artist");
        searchBox.setSingleLine();
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setOnEditorActionListener((v, action, event) -> {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(v.getWindowToken(), 0);
            reload();
            return true;
        });
        root.addView(searchBox);

        genre = new Spinner(this);
        genre.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, GENRES));
        genre.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int last;
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos != last) { last = pos; reload(); }
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(genre);

        status = text("", 14, Color.LTGRAY);
        status.setPadding(dp(16), dp(8), dp(16), dp(8));
        status.setOnClickListener(v -> reload());
        root.addView(status);

        ListView list = new ListView(this);
        adapter = new Songs();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> play(pos));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(playerBar());
        setContentView(root);
        open(0);

        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private View playerBar() {
        LinearLayout bar = column();
        bar.setBackgroundColor(Color.rgb(28, 28, 36));
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        nowPlaying = text("", 15, Color.WHITE);
        nowPlaying.setSingleLine();
        nowPlaying.setEllipsize(TextUtils.TruncateAt.END);
        nowPlaying.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(nowPlaying);
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (PlayerService.running != null) PlayerService.running.seek(s.getProgress());
            }
        });
        bar.addView(seek);
        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER);
        controls.addView(control(android.R.drawable.ic_media_previous, "Previous", PlayerService.PREV));
        playButton = control(android.R.drawable.ic_media_play, "Play or pause", PlayerService.TOGGLE);
        controls.addView(playButton);
        controls.addView(control(android.R.drawable.ic_media_next, "Next", PlayerService.NEXT));
        bar.addView(controls);
        return bar;
    }

    private ImageButton control(int icon, String label, String action) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setContentDescription(label);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(24), dp(8), dp(24), dp(8));
        b.setOnClickListener(v -> { if (PlayerService.running != null) send(action); });
        return b;
    }

    private void send(String action) {
        startForegroundService(new Intent(this, PlayerService.class).setAction(action));
    }

    private void play(int pos) {
        PlayerService.queue = new ArrayList<>(shown);
        PlayerService.index = pos;
        send(PlayerService.PLAY);
    }

    private void open(int n) {
        tab = n;
        for (int i = 0; i < TABS.length; i++)
            tabButtons[i].setTextColor(i == n ? ACCENT : Color.GRAY);
        searchBox.setVisibility(n == 1 ? View.VISIBLE : View.GONE);
        genre.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        reload();
    }

    private void reload() {
        final int mine = ++request;
        final int where = tab;
        final String query = searchBox.getText().toString().trim();
        final String chosen = genre.getSelectedItemPosition() <= 0 ? null : GENRES[genre.getSelectedItemPosition()];
        shown.clear();
        adapter.notifyDataSetChanged();
        status.setVisibility(View.VISIBLE);
        if (where == 1 && query.isEmpty()) {
            status.setText("Type a song or artist, then press search");
            return;
        }
        if (where == 3) {
            String perm = Build.VERSION.SDK_INT >= 33
                    ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                status.setText("Tap here to allow access to your music");
                requestPermissions(new String[]{perm}, 2);
                return;
            }
        }
        status.setText("Loading…");
        NET.execute(() -> {
            try {
                List<Track> result = where == 0 ? Api.trending(chosen)
                        : where == 1 ? Api.search(query)
                        : where == 2 ? Library.downloads(this) : Library.onPhone(this);
                Set<String> ids = new HashSet<>();
                for (Track t : Library.downloads(this)) ids.add(t.id);
                ui.post(() -> {
                    if (mine != request) return; // an older answer arrived late
                    saved.clear();
                    saved.addAll(ids);
                    shown.clear();
                    shown.addAll(result);
                    adapter.notifyDataSetChanged();
                    status.setText("No songs here");
                    status.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    if (mine == request) status.setText("Could not load (" + e.getMessage() + "). Tap to retry.");
                });
            }
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == 2 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) reload();
    }

    private void download(Track t) {
        if (!BUSY.add(t.id)) return;
        adapter.notifyDataSetChanged();
        NET.execute(() -> {
            String message;
            boolean ok = false;
            try {
                Library.download(getApplicationContext(), t);
                message = "Downloaded " + t.title;
                ok = true;
            } catch (Exception e) {
                message = "Download failed: " + e.getMessage();
            }
            final String text = message;
            final boolean success = ok;
            ui.post(() -> {
                BUSY.remove(t.id);
                if (success) saved.add(t.id);
                adapter.notifyDataSetChanged();
                Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void confirmDelete(Track t) {
        new AlertDialog.Builder(this).setMessage("Delete " + t.title + "?")
                .setPositiveButton("Delete", (d, w) -> {
                    try { Library.delete(this, t); } catch (Exception e) {
                        Toast.makeText(this, "Could not delete", Toast.LENGTH_SHORT).show();
                    }
                    reload();
                })
                .setNegativeButton("Keep", null).show();
    }

    private void picture(ImageView view, String url) {
        view.setTag(url);
        Bitmap cached = url.isEmpty() ? null : images.get(url);
        if (cached != null) { view.setImageBitmap(cached); return; }
        view.setImageResource(R.drawable.ic_app);
        if (url.isEmpty()) return;
        NET.execute(() -> {
            try {
                byte[] data = Api.bytes(url);
                Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bm == null) return;
                images.put(url, bm);
                ui.post(() -> { if (url.equals(view.getTag())) view.setImageBitmap(bm); });
            } catch (Exception ignored) { }
        });
    }

    private class Songs extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View old, ViewGroup parent) {
            Track t = shown.get(i);
            LinearLayout r = row();
            r.setPadding(dp(12), dp(8), dp(8), dp(8));
            ImageView art = new ImageView(MainActivity.this);
            r.addView(art, new LinearLayout.LayoutParams(dp(52), dp(52)));
            picture(art, t.art);
            LinearLayout words = column();
            words.setPadding(dp(12), 0, dp(8), 0);
            for (String s : new String[]{t.title, t.artist}) {
                boolean first = words.getChildCount() == 0;
                TextView v = text(s, first ? 16 : 13, first ? Color.WHITE : Color.GRAY);
                v.setSingleLine();
                v.setEllipsize(TextUtils.TruncateAt.END);
                words.addView(v);
            }
            r.addView(words, weighted());

            boolean online = tab < 2;
            if (tab == 2 || (online && (t.downloadable || saved.contains(t.id)))) {
                Button b = new Button(MainActivity.this, null, android.R.attr.borderlessButtonStyle);
                b.setFocusable(false); // lets the row itself stay tappable
                b.setTextColor(ACCENT);
                if (tab == 2) {
                    b.setText("Delete");
                    b.setOnClickListener(v -> confirmDelete(t));
                } else if (saved.contains(t.id)) {
                    b.setText("Saved");
                    b.setEnabled(false);
                } else {
                    b.setText(BUSY.contains(t.id) ? "…" : "Download");
                    b.setOnClickListener(v -> download(t));
                }
                r.addView(b);
            }
            return r;
        }
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private TextView text(String s, int size, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        if (size >= 20) v.setPadding(dp(16), dp(12), dp(16), dp(12));
        return v;
    }

    @Override protected void onResume() { super.onResume(); ui.post(tick); }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }
}
