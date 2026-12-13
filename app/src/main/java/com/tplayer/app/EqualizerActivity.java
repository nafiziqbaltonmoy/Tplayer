package com.tplayer.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

public class EqualizerActivity extends Activity {
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fx.init(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);
        setContentView(scroll);
        build();
    }

    private void build() {
        root.removeAllViews();
        label("Equalizer").setTextSize(22);
        if (Fx.eq == null) {
            label("This phone does not offer an equalizer.");
            return;
        }
        Switch on = new Switch(this);
        on.setText("Enabled");
        on.setChecked(Fx.eq.getEnabled());
        on.setOnCheckedChangeListener((v, checked) -> {
            Fx.eq.setEnabled(checked);
            if (Fx.bass != null) Fx.bass.setEnabled(checked);
            Fx.prefs(this).edit().putBoolean("on", checked).apply();
        });
        root.addView(on);

        label("Preset");
        Spinner presets = new Spinner(this);
        List<String> names = new ArrayList<>();
        names.add("Choose a preset");
        for (short i = 0; i < Fx.eq.getNumberOfPresets(); i++) names.add(Fx.eq.getPresetName(i));
        presets.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        presets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, android.view.View v, int pos, long id) {
                if (pos == 0) return;
                Fx.eq.usePreset((short) (pos - 1));
                for (short band = 0; band < Fx.eq.getNumberOfBands(); band++)
                    Fx.prefs(EqualizerActivity.this).edit()
                            .putInt("band" + band, Fx.eq.getBandLevel(band)).apply();
                build(); // move the sliders to the preset
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(presets);

        short[] range = Fx.eq.getBandLevelRange(); // millibels
        for (short i = 0; i < Fx.eq.getNumberOfBands(); i++) {
            final short band = i;
            int hz = Fx.eq.getCenterFreq(band) / 1000;
            String name = hz >= 1000 ? (hz / 1000f) + " kHz" : hz + " Hz";
            TextView title = label("");
            slider(range[1] - range[0], Fx.eq.getBandLevel(band) - range[0], p -> {
                int level = p + range[0];
                title.setText(name + "   " + Math.round(level / 100f) + " dB");
                Fx.eq.setBandLevel(band, (short) level);
                Fx.prefs(this).edit().putInt("band" + band, level).apply();
            });
        }
        if (Fx.bass != null) {
            label("Bass boost");
            slider(1000, Fx.prefs(this).getInt("bass", 0), p -> {
                Fx.bass.setStrength((short) p);
                Fx.prefs(this).edit().putInt("bass", p).apply();
            });
        }
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, 24, 0, 8);
        root.addView(t);
        return t;
    }

    private void slider(int max, int value, IntConsumer change) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        change.accept(value);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean fromUser) {
                if (fromUser) change.accept(p);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        root.addView(s);
    }
}
