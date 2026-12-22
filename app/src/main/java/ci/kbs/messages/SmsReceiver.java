package ci.kbs.messages;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** SMS entrant : l'application par défaut est la seule à le recevoir, elle doit donc l'enregistrer. */
public class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0 || parts[0] == null) return;
        Context c = context.getApplicationContext();
        StringBuilder sb = new StringBuilder();
        for (SmsMessage p : parts) if (p != null && p.getDisplayMessageBody() != null) sb.append(p.getDisplayMessageBody());
        String from = parts[0].getDisplayOriginatingAddress(), body = sb.toString();
        final String address = from == null || from.isEmpty() ? "Inconnu" : from;
        long sent = parts[0].getTimestampMillis();
        int sub = intent.getIntExtra("subscription", -1);
        PendingResult done = goAsync();
        new Thread(() -> {
            try {
                // Enregistrer d'abord : rien de ce qui suit ne doit pouvoir faire perdre le message.
                Sms.store(c, address, body, System.currentTimeMillis(), sent, false, Telephony.Sms.MESSAGE_TYPE_INBOX, sub);
                String key = Store.key(address);
                boolean spam = Store.has(c, "blocked", key) || (Store.hasWord(c, body) && !Sms.isContact(c, address));
                if (!spam && !MainActivity.isShowing(key)) Notif.incoming(c, address, body);
                MainActivity.changed();
            } finally { done.finish(); }
        }).start();
    }
}
