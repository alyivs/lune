package app.lune;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/** Only exists so Android doesn't kill the app in the middle of a download. */
public final class DownloadService extends Service {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Downloader.channel(this);
        Notification n = DownloadNote.service(this);
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (Downloader.active() == 0) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
