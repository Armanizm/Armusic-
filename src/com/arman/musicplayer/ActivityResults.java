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

/** Results from system pickers and write requests (backup, M3U, covers, tag fixes, ...). Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class ActivityResults {
    final MainActivity ma;

    ActivityResults(MainActivity ma) { this.ma = ma; }

    void onActivityResult(int req, int res, Intent data) {
        if (req == Folders.REQ_PICK) { if (res == RESULT_OK && data != null && data.getData() != null) Folders.onPicked(ma, data.getData()); return; }   // v26.0
        if (req == REQ_EXPORT && res == RESULT_OK && data != null && data.getData() != null) { ma.backupIo.doExport(data.getData()); return; }
        if (req == REQ_M3U_OUT) { if (res == RESULT_OK && data != null && data.getData() != null &&
                ma.pendingM3u != null) ma.backupIo.writeM3u(data.getData(), ma.pendingM3u); ma.pendingM3u = null; return; }
        if (req == MainActivity.REQ_OPML_IN) { if (res == RESULT_OK && data != null && data.getData() != null) ma.spokenScreen.importOpml(data.getData()); return; }   // v22.8
        if (req == MainActivity.REQ_OPML_OUT) { if (res == RESULT_OK && data != null && data.getData() != null) ma.spokenScreen.exportOpml(data.getData()); return; }
        if (req == REQ_M3U_IN) { if (res == RESULT_OK && data != null && data.getData() != null) ma.backupIo.readM3u(data.getData()); return; }
        if (req == REQ_IMPORT && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri u = data.getData();
            ma.new SBuilder(ma).setTitle("Restore this backup?")
                    .setMessage("Your current playlists, favorites, stats and settings will be replaced.")
                    .setPositiveButton("Restore", (d, w) -> ma.backupIo.doImport(u)).setNegativeButton("Cancel", null).show();
            return;
        }
        if (req == 12) { if (res == RESULT_OK && ma.tagEditor.pendingDeletes != null) ma.tagEditor.onDeletedMany(ma.tagEditor.pendingDeletes); ma.tagEditor.pendingDeletes = null; }   // v20.1 multi-select
        else if (req == 10) { if (res == RESULT_OK && ma.pendingDelete != null) ma.tagEditor.onDeleted(ma.pendingDelete); ma.pendingDelete = null; }
        else if (req == 11) { if (res == RESULT_OK && ma.pendingDelete != null) ma.tagEditor.requestDelete(ma.pendingDelete); }
        else if (req == REQ_COVER_PICK) { if (res == RESULT_OK && data != null && data.getData() != null) ma.tagEditor.onCoverPicked(data.getData()); }
        else if (req == REQ_COVER_WRITE) { if (res == RESULT_OK && ma.coverTargets != null &&
                ma.coverJpeg != null) ma.tagEditor.writeCovers(ma.coverTargets, ma.coverJpeg); }
        else if (req == 13) { if (res == RESULT_OK && ma.pendingBatch != null) ma.tagEditor.performBatch(ma.pendingBatch,
                ma.pendingBatchVals); ma.pendingBatch = null; }
        else if (req == REQ_FIX_WRITE) {
            if (ma.pendingFix != null) { if (res == RESULT_OK) ma.tagEditor.performFix(ma.pendingFix, ma.pendingFixDone); else ma.toast("Nothing changed"); }
            ma.pendingFix = null;
        }
        else if (req == 12) { if (res == RESULT_OK && ma.pendingEdit != null) ma.tagEditor.performEdit(ma.pendingEdit,
                ma.pendingEditValues); ma.pendingEdit = null; }
    }
}
