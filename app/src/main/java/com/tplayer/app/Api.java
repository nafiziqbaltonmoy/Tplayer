package com.tplayer.app;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Audius public catalogue. */
public class Api {
    private static final String BASE = "https://api.audius.co/v1";
    private static final String APP = "Tplayer";

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("Server said " + code);
        }
        return c;
    }

    static byte[] bytes(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    static List<Track> trending(String genre) throws Exception {
        String url = BASE + "/tracks/trending?app_name=" + APP;
        if (genre != null) url += "&genre=" + Uri.encode(genre);
        return parse(url);
    }

    static List<Track> search(String query) throws Exception {
        return parse(BASE + "/tracks/search?app_name=" + APP + "&query=" + Uri.encode(query));
    }

    private static List<Track> parse(String url) throws Exception {
        JSONArray data = new JSONObject(new String(bytes(url), "UTF-8")).getJSONArray("data");
        List<Track> list = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.getJSONObject(i);
            if (!o.optBoolean("is_streamable", true)) continue;
            Track t = new Track();
            t.id = "audius:" + o.getString("id");
            t.title = o.optString("title");
            JSONObject user = o.optJSONObject("user");
            t.artist = user == null ? "" : user.optString("name");
            JSONObject art = o.optJSONObject("artwork");
            t.art = art == null ? "" : art.optString("150x150");
            t.source = BASE + "/tracks/" + o.getString("id") + "/stream?app_name=" + APP;
            t.downloadable = o.optBoolean("is_downloadable") || o.optBoolean("downloadable");
            list.add(t);
        }
        return list;
    }
}
