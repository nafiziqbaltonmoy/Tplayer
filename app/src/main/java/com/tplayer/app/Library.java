package com.tplayer.app;

import android.content.Context;
import android.database.Cursor;
import android.os.Environment;
import android.provider.MediaStore;
import org.json.JSONArray;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Downloaded songs and songs already on the phone. */
public class Library {

    private static File index(Context c) {
        return new File(c.getFilesDir(), "downloads.json");
    }

    static synchronized List<Track> downloads(Context c) {
        List<Track> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(index(c).toPath()), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                Track t = Track.fromJson(a.getJSONObject(i));
                if (new File(t.source).exists()) list.add(t);
            }
        } catch (Exception ignored) {
            // No downloads yet.
        }
        return list;
    }

    private static synchronized void save(Context c, List<Track> list) throws Exception {
        JSONArray a = new JSONArray();
        for (Track t : list) a.put(t.toJson());
        Files.write(index(c).toPath(), a.toString().getBytes("UTF-8"));
    }

    static boolean has(Context c, String id) {
        for (Track t : downloads(c)) if (t.id.equals(id)) return true;
        return false;
    }

    /** Runs on a background thread. */
    static void download(Context c, Track t) throws Exception {
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        String name = t.id.replaceAll("[^A-Za-z0-9]", "_") + ".mp3";
        File done = new File(dir, name), part = new File(dir, name + ".part");
        HttpURLConnection conn = Api.open(t.source);
        try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[32768];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } catch (Exception e) {
            part.delete();
            throw e;
        } finally {
            conn.disconnect();
        }
        if (!part.renameTo(done)) throw new Exception("Could not save the file");
        Track saved = Track.fromJson(t.toJson());
        saved.source = done.getAbsolutePath();
        synchronized (Library.class) {
            List<Track> list = downloads(c);
            list.removeIf(x -> x.id.equals(saved.id));
            list.add(0, saved);
            save(c, list);
        }
    }

    static synchronized void delete(Context c, Track t) throws Exception {
        new File(t.source).delete();
        List<Track> list = downloads(c);
        list.removeIf(x -> x.id.equals(t.id));
        save(c, list);
    }

    static List<Track> onPhone(Context c) {
        List<Track> list = new ArrayList<>();
        String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
        try (Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE)) {
            while (q != null && q.moveToNext()) {
                Track t = new Track();
                t.id = "phone:" + q.getLong(0);
                t.title = q.getString(1);
                t.artist = q.getString(2);
                t.source = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI + "/" + q.getLong(0);
                list.add(t);
            }
        }
        return list;
    }
}
