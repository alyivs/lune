package app.lune;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The download notification buttons: hold/resume and cancel. */
public final class DownloadAction extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        String what = in.getStringExtra("what");
        int id = in.getIntExtra("id", 0);
        if ("pause".equals(what)) {
            if (Downloader.paused()) {
                Downloader.resumeAll();
            } else {
                Downloader.pauseAll();
            }
        } else if ("cancel".equals(what)) {
            Downloader.cancel(id);
        }
    }
}
