package com.tplayer.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.IBinder;
import android.os.PowerManager;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Keeps music playing with the screen off and shows lock-screen controls. */
public class PlayerService extends Service {
    static final String PLAY = "play", TOGGLE = "toggle", NEXT = "next", PREV = "prev", STOP = "stop";
    static List<Track> queue = new ArrayList<>();
    static int index;
    static PlayerService running;

    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean prepared, wantPlay;
    private int failures;

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); } // headphones pulled out
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        running = this;
        Fx.init(this);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(change -> { if (change < 0) pause(); })
                .build();
        player = new MediaPlayer();
        player.setAudioAttributes(attrs);
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        player.setOnPreparedListener(mp -> {
            prepared = true;
            failures = 0;
            if (wantPlay) resume(); else update();
        });
        player.setOnCompletionListener(mp -> { if (prepared) skip(1); });
        player.setOnErrorListener((mp, what, extra) -> {
            prepared = false;
            Toast.makeText(this, "Could not play this song", Toast.LENGTH_SHORT).show();
            if (++failures < 3) skip(1); else { wantPlay = false; update(); }
            return true;
        });
        session = new MediaSession(this, "Tplayer");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
            @Override public void onSeekTo(long pos) { seek((int) pos); }
        });
        session.setActive(true);
        NotificationChannel ch = new NotificationChannel("play", "Playback", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, notification());
        String a = intent == null ? null : intent.getAction();
        if (PLAY.equals(a)) load();
        else if (TOGGLE.equals(a)) { if (wantPlay) pause(); else resume(); }
        else if (NEXT.equals(a)) skip(1);
        else if (PREV.equals(a)) skip(-1);
        else if (STOP.equals(a)) { stopForeground(true); stopSelf(); }
        return START_NOT_STICKY;
    }

    Track current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    private void load() {
        Track t = current();
        if (t == null) return;
        prepared = false;
        wantPlay = true;
        try {
            player.reset();
            player.setAudioSessionId(Fx.session);
            if (t.source.startsWith("/")) player.setDataSource(t.source);
            else player.setDataSource(this, Uri.parse(t.source));
            player.prepareAsync();
        } catch (Exception e) {
            Toast.makeText(this, "Could not open this song", Toast.LENGTH_SHORT).show();
            wantPlay = false;
        }
        update();
    }

    void skip(int step) {
        if (queue.isEmpty()) return;
        index = (index + step + queue.size()) % queue.size();
        load();
    }

    void resume() {
        wantPlay = true;
        if (prepared && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            player.start();
        update();
    }

    void pause() {
        wantPlay = false;
        if (prepared && player.isPlaying()) player.pause();
        update();
    }

    void seek(int ms) {
        if (prepared) player.seekTo(ms);
        update();
    }

    boolean playing() { return wantPlay; }
    int position() { return prepared ? player.getCurrentPosition() : 0; }
    int duration() { return prepared ? Math.max(0, player.getDuration()) : 0; }

    private void update() {
        Track t = current();
        if (t != null) {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        }
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
                .setState(wantPlay ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position(), 1f).build());
        getSystemService(NotificationManager.class).notify(1, notification());
    }

    private Notification.Action action(int icon, String label, String what) {
        PendingIntent pi = PendingIntent.getService(this, what.hashCode(),
                new Intent(this, PlayerService.class).setAction(what), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(icon, label, pi).build();
    }

    private Notification notification() {
        Track t = current();
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "play")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(t == null ? "Tplayer" : t.title)
                .setContentText(t == null ? "" : t.artist)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(action(android.R.drawable.ic_media_previous, "Previous", PREV))
                .addAction(action(wantPlay ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        "Play or pause", TOGGLE))
                .addAction(action(android.R.drawable.ic_media_next, "Next", NEXT))
                .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Close", STOP))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    @Override public void onDestroy() {
        running = null;
        unregisterReceiver(noisy);
        audio.abandonAudioFocusRequest(focus);
        player.release();
        session.release();
        super.onDestroy();
    }
}
