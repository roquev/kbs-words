package ci.kbs.messages;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;

/** « Répondre par SMS » quand on refuse un appel. */
public class RespondService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String text = i == null ? null : i.getStringExtra(Intent.EXTRA_TEXT);
        Uri to = i == null ? null : i.getData();
        if (text == null || to == null) { stopSelf(id); return START_NOT_STICKY; }
        new Thread(() -> {
            for (String a : MainActivity.numbers(to)) if (!Sms.send(getApplicationContext(), a, text, 0)) Notif.info(getApplicationContext(), "SMS non envoyé", text);
            MainActivity.changed();
            stopSelf(id);
        }).start();
        return START_NOT_STICKY;
    }
}
