package ci.kbs.messages;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Accusés d'envoi, réponse depuis la notification et échéances des SMS programmés. */
public class ActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent i) {
        Context c = context.getApplicationContext();
        String a = i.getAction();
        if (a == null) return;
        int code = getResultCode();
        Bundle typed = RemoteInput.getResultsFromIntent(i);
        PendingResult done = goAsync();
        new Thread(() -> {
            try { handle(c, i, a, code, typed); } catch (Exception ignored) { } finally { done.finish(); }
        }).start();
    }

    private static void handle(Context c, Intent i, String a, int code, Bundle typed) {
        String address = i.getStringExtra("address");
        switch (a) {
            case "SENT":
                Sms.onSent(c, Uri.parse(i.getStringExtra("uri")), code == Sms.OK, i.getBooleanExtra("last", true));
                break;
            case "DELIVERED":
                byte[] pdu = i.getByteArrayExtra("pdu");
                SmsMessage m = pdu == null ? null : SmsMessage.createFromPdu(pdu, i.getStringExtra("format"));
                if (m != null) Sms.onDelivered(c, Uri.parse(i.getStringExtra("uri")), m.getStatus());
                break;
            case "READ":
                Sms.markRead(c, Telephony.Threads.getOrCreateThreadId(c, address));
                Notif.clear(c, address);
                break;
            case "REPLY":
                CharSequence t = typed == null ? null : typed.getCharSequence("text");
                Notif.clear(c, address);
                if (t != null && t.length() > 0) {
                    if (!Sms.send(c, address, t.toString(), Store.state(c).optInt("sim"))) Notif.info(c, "Réponse non envoyée", t.toString());
                    Sms.markRead(c, Telephony.Threads.getOrCreateThreadId(c, address));
                }
                break;
            case "DUE":
                Schedule.fire(c);
                break;
            default: return;
        }
        MainActivity.changed();
    }
}
