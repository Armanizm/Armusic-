package com.arman.musicplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** EQ per output: headphones, Bluetooth and speaker each keep their own equalizer. (Moved from V12 in v17.9, code unchanged.) */
final class EqPerOutput {
    private EqPerOutput() {}

    // ---------------- 10. EQ per output ----------------
    static String route(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            String r = "speaker";
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "bt";
                if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) r = "wired";
            }
            return r;
        } catch (Throwable t) { return "speaker"; }
    }

    /** Swaps the saved EQ when the output changes. Returns true when new settings were loaded. */
    static boolean switchEq(Context c, android.media.audiofx.Equalizer eq) {
        if (eq == null) return false;
        try {
            SharedPreferences fx = c.getSharedPreferences("fx", Context.MODE_PRIVATE);
            if (!c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("eqPerOutput", true)) return false;
            String now = route(c), was = fx.getString("eqRoute", null);
            if (now.equals(was)) return false;
            SharedPreferences.Editor e = fx.edit().putString("eqRoute", now);
            short nb = eq.getNumberOfBands();
            if (was != null) {   // remember how it was tuned for the old output
                e.putInt(was + "_preset", fx.getInt("preset", -1)).putBoolean(was + "_on", fx.getBoolean("eqOn", true)).putBoolean(was + "_saved", true);
                for (short b = 0; b < nb; b++) e.putInt(was + "_band" + b, fx.getInt("band" + b, 0));
            }
            boolean load = fx.getBoolean(now + "_saved", false);
            if (load) {
                int preset = fx.getInt(now + "_preset", -1);
                e.putInt("preset", preset).putBoolean("eqOn", fx.getBoolean(now + "_on", true));
                for (short b = 0; b < nb; b++) e.putInt("band" + b, fx.getInt(now + "_band" + b, 0));
                e.apply();
                if (preset >= 0 && preset < eq.getNumberOfPresets()) eq.usePreset((short) preset);
                else for (short b = 0; b < nb; b++) eq.setBandLevel(b, (short) fx.getInt(now + "_band" + b, 0));
                return true;
            }
            e.apply();
        } catch (Throwable t) { AppLog.w("switchEq", t); }
        return false;
    }
}
