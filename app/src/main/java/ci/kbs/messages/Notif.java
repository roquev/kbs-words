package ci.kbs.messages;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;

final class Notif {
    private Notif() {}
    static final String MSG = "messages", INFO = "infos";

    static NotificationManager nm(Context c) { return c.getSystemService(NotificationManager.class); }

    static void channels(Context c) {
        NotificationChannel m = new NotificationChannel(MSG, "Nouveaux SMS", NotificationManager.IMPORTANCE_HIGH);
        m.enableVibration(true);
        m.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm(c).createNotificationChannel(m);
        nm(c).createNotificationChannel(new NotificationChannel(INFO, "SMS programmés et alertes", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static void incoming(Context c, String address, String body) {
        channels(c);
        String key = Store.key(address);
        boolean hide = Store.has(c, "priv", key) || Store.state(c).optBoolean("hideNotif");
        PendingIntent open = open(c, address);
        Notification.Builder b = new Notification.Builder(c, MSG).setSmallIcon(R.drawable.ic_notif).setColor(0xFF7A1B45)
                .setAutoCancel(true).setContentIntent(open).setCategory(Notification.CATEGORY_MESSAGE);
        if (hide) {
            b.setContentTitle("KBS Messages").setContentText("Nouveau message");
        } else {
            String n = Sms.nameOf(c, address);
            b.setContentTitle(n == null ? address : n).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body));
            b.addAction(action(c, "Marquer comme lu", "READ", address, null, PendingIntent.FLAG_IMMUTABLE));
            if (!address.matches(".*[A-Za-z].*")) {
                RemoteInput in = new RemoteInput.Builder("text").setLabel("Votre réponse").build();
                b.addAction(action(c, "Répondre", "REPLY", address, in, Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            }
        }
        nm(c).notify(key, 1, b.build());
    }

    private static Notification.Action action(Context c, String label, String act, String address, RemoteInput in, int flag) {
        Intent i = new Intent(c, ActionReceiver.class).setAction(act).setData(Uri.fromParts("kbs", address, null)).putExtra("address", address);
        PendingIntent p = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | flag);
        Notification.Action.Builder b = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_notif), label, p);
        if (in != null) b.addRemoteInput(in);
        return b.build();
    }

    static PendingIntent open(Context c, String address) {
        Intent i = new Intent(c, MainActivity.class).setAction("OPEN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (address != null) i.setData(Uri.fromParts("kbs", address, null)).putExtra("address", address);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void info(Context c, String title, String text) {
        channels(c);
        nm(c).notify("info", (int) (System.currentTimeMillis() % 100000), new Notification.Builder(c, INFO).setSmallIcon(R.drawable.ic_notif)
                .setColor(0xFF7A1B45).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).setContentIntent(open(c, null)).build());
    }

    static void clear(Context c, String address) { nm(c).cancel(Store.key(address), 1); }
}
