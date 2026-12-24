package com.arman.musicplayer;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;

/**
 * v18.0: who may browse the library (v18.5: PlayerService MediaLibrarySession; was AutoService). Android Auto / Automotive, system UI and media
 * controllers, Google Assistant / Search, our own package, and any system app (system UID or system image).
 * Everyone else gets an empty root, so they can still connect (Bluetooth / system stays happy) but see no titles.
 */
final class AutoCallers {
    private AutoCallers() {}

    static final String[] ALLOWED = {
            "com.google.android.projection.gearhead",          // Android Auto
            "com.google.android.apps.automotive.templates.host",
            "com.google.android.carassistant",
            "com.android.car.media",                            // Android Automotive media centre
            "com.google.android.car.media",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.googlequicksearchbox",          // Assistant / Search
            "com.google.android.apps.googleassistant",
            "com.google.android.wearable.app",
            "com.google.android.gms",
    };

    /** Pure decision, unit-tested: our own uid, system/root uid, a system app, or an allowlisted package.
     *  (The platform MediaBrowserService already rejects a package name that does not belong to the caller's uid.) */
    static boolean trusted(String pkg, int uid, String ownPkg, int ownUid, boolean systemApp) {
        if (uid == ownUid || uid == Process.SYSTEM_UID || uid == 0) return true;
        if (pkg == null) return false;
        if (systemApp) return true;
        for (String a : ALLOWED) if (a.equals(pkg)) return true;
        return false;
    }

    static boolean trusted(Context c, String pkg, int uid) {
        return trusted(pkg, uid, c.getPackageName(), Process.myUid(), isSystem(c, pkg, uid));
    }

    /** The package really belongs to the uid, and is installed on the system image or signed with the platform key. */
    static boolean isSystem(Context c, String pkg, int uid) {
        if (pkg == null) return false;
        try {
            PackageManager pm = c.getPackageManager();
            String[] own = pm.getPackagesForUid(uid);
            boolean match = false;
            if (own != null) for (String o : own) if (pkg.equals(o)) { match = true; break; }
            if (!match) return false;
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            if ((ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) return true;
            return pm.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH;
        } catch (Throwable e) {
            return false;
        }
    }
}
