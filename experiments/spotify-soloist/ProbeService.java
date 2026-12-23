package pt.radiodopai.soloistprobe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

/** Keep the diagnostic process available while the user opens Spotify. */
public final class ProbeService extends Service {
    private PowerManager.WakeLock wake;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("spotify-probe", "Teste Spotify Connect",
                NotificationManager.IMPORTANCE_LOW));
        Intent open = new Intent(this, ProbeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "spotify-probe")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Teste Spotify Connect")
                .setContentText("Toca para regressar ao diagnóstico.")
                .setContentIntent(pending).setOngoing(true).build());
        if (wake == null) {
            wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "radiodopai:soloistprobe");
            wake.acquire(10 * 60 * 1000L);
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        if (wake != null && wake.isHeld()) wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
