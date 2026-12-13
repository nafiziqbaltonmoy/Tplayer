package com.tplayer.app;

import org.json.JSONException;
import org.json.JSONObject;

/** One song, whether it is online, downloaded, or already on the phone. */
public class Track {
    String id = "", title = "", artist = "", art = "", source = "";
    boolean downloadable;

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("title", title).put("artist", artist)
                .put("art", art).put("source", source);
    }

    static Track fromJson(JSONObject o) {
        Track t = new Track();
        t.id = o.optString("id");
        t.title = o.optString("title");
        t.artist = o.optString("artist");
        t.art = o.optString("art");
        t.source = o.optString("source");
        return t;
    }
}
