package com.tplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;

/** Equalizer and bass boost, tied to the player's audio session. */
public class Fx {
    static int session;
    static Equalizer eq;
    static BassBoost bass;

    static synchronized void init(Context c) {
        if (session != 0) return;
        session = ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).generateAudioSessionId();
        SharedPreferences p = prefs(c);
        boolean on = p.getBoolean("on", true);
        try {
            eq = new Equalizer(0, session);
            for (short b = 0; b < eq.getNumberOfBands(); b++)
                eq.setBandLevel(b, (short) p.getInt("band" + b, 0));
            eq.setEnabled(on);
        } catch (RuntimeException e) {
            eq = null; // Some phones have no equalizer.
        }
        try {
            bass = new BassBoost(0, session);
            bass.setStrength((short) p.getInt("bass", 0));
            bass.setEnabled(on);
        } catch (RuntimeException e) {
            bass = null;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("fx", Context.MODE_PRIVATE);
    }
}
