package com.arman.musicplayer;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Environment;
import android.widget.PopupMenu;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.arman.musicplayer.MainActivity.*;

import static com.arman.musicplayer.MainActivity.*;

/** Podcast RSS episode loading and parsing. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class PodcastFeed {
    private PodcastFeed() {}

    static List<PlayerService.Track> podcastEpisodes(Ent e, int max) {
        List<PlayerService.Track> out = new ArrayList<>();
        try (java.io.InputStream is = SpokenScreen.openFollow(e.id)) {
            org.xmlpull.v1.XmlPullParser x = android.util.Xml.newPullParser();
            x.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            x.setInput(is, null);
            parseEpisodes(x, e, max, out);
        } catch (Exception ignored) { AppLog.w("PodcastFeed/podcastEpisodes", ignored); }
        return out;
    }
    /** v16.6 (moved out of podcastEpisodes unchanged, for tests): RSS items -> episodes, appended to out. */
    static void parseEpisodes(org.xmlpull.v1.XmlPullParser x, Ent e, int max, List<PlayerService.Track> out) throws Exception {
        java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", java.util.Locale.US);
        java.text.SimpleDateFormat show = new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US);
        {
            boolean inItem = false;
            String title = null, url = null, date = null, dur = null, img = null, chanImg = null, desc = null, chUrl = null;
            List<Chapters.Ch> psc = new ArrayList<>();
            int ev;
            while ((ev = x.next()) != org.xmlpull.v1.XmlPullParser.END_DOCUMENT && out.size() < max) {
                String n = x.getName();
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    if ("item".equals(n)) { inItem = true; title = url = date = dur = img = desc = chUrl = null; psc = new ArrayList<>(); }
                    else if (inItem && "podcast:chapters".equals(n)) chUrl = x.getAttributeValue(null, "url");   // v24.2
                    else if (inItem && "psc:chapter".equals(n)) {
                        long ms = Chapters.parseTime(x.getAttributeValue(null, "start"));
                        String ct = x.getAttributeValue(null, "title");
                        if (ms >= 0 && ct != null && !ct.trim().isEmpty()) psc.add(new Chapters.Ch(ms, ct.trim()));
                    }
                    else if (inItem && ("content:encoded".equals(n) || ("description".equals(n) && desc == null) ||
                            ("itunes:summary".equals(n) && desc == null))) { try { desc = x.nextText(); } catch (Exception ignored) {
                            AppLog.w("PodcastFeed/parseEpisodes", ignored); } }
                    else if (inItem && "title".equals(n)) title = x.nextText();
                    else if (inItem && "enclosure".equals(n)) {
                        String type = x.getAttributeValue(null, "type");
                        if (type == null || type.startsWith("audio")) url = x.getAttributeValue(null, "url");
                    }
                    else if (inItem && "pubDate".equals(n)) date = x.nextText();
                    else if (inItem && "itunes:duration".equals(n)) dur = x.nextText();
                    else if ("itunes:image".equals(n)) { String h = x.getAttributeValue(null, "href"); if (inItem) img = h;
                            else if (chanImg == null) chanImg = h; }
                } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG && "item".equals(n)) {
                    inItem = false;
                    if (url == null || title == null) continue;
                    long d = SpokenScreen.parseDur(dur);
                    String when = "";
                    long whenMs = 0;
                    try { if (date != null) { java.util.Date dd = in.parse(date.trim()); whenMs = dd.getTime(); when = Tr.on ? Jalali.date(whenMs) : show.format(dd);
                            } } catch (Exception ignored) { AppLog.w("PodcastFeed/parseEpisodes#2", ignored); }
                    String sub = when + (d > 0 ? (when.isEmpty() ? "" : " • ") + fmt(d) : "");
                    PlayerService.Track t = new PlayerService.Track(title.trim(), sub.isEmpty() ? e.name : sub, url, false);
                    t.artist = e.name; t.album = e.name; t.duration = d; t.source = "Podcast";
                    t.art = img != null ? img : (e.art != null ? e.art : chanImg);
                    t.downloadUrl = url;
                    t.dateAdded = whenMs;
                    if (desc != null && desc.length() > 20000) desc = desc.substring(0, 20000);
                    t.desc = desc;
                    t.chapUrl = chUrl;
                    t.chapIn = Chapters.encode(psc.size() >= 2 ? psc : Chapters.fromText(desc));
                    out.add(t);
                }
            }
        }
    }
}
