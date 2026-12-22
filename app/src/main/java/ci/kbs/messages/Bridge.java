package ci.kbs.messages;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.provider.Telephony;
import android.webkit.JavascriptInterface;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fonctions appelées par assets/api.js. Les lectures longues répondent par un événement. */
public final class Bridge {
    private final MainActivity a;
    private final Context c;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    Bridge(MainActivity a) { this.a = a; this.c = a.getApplicationContext(); }

    interface Job { void run() throws Exception; }
    void bg(Job j) {
        io.execute(() -> { try { j.run(); } catch (Exception e) { a.event("toast", JSONObject.quote("Opération impossible sur ce téléphone")); } });
    }
    void close() { io.shutdown(); }

    @JavascriptInterface public String getState() { return Store.state(c).toString(); }
    @JavascriptInterface public void saveState(String s) {
        try { Store.prefs(c).edit().putString("state", new JSONObject(s).toString()).apply(); } catch (Exception ignored) { }
    }
    @JavascriptInterface public boolean isDefault() { return Sms.isDefault(c); }
    @JavascriptInterface public void requestDefault() { a.runOnUiThread(a::askDefault); }
    @JavascriptInterface public void ready() { a.runOnUiThread(a::onReady); }

    @JavascriptInterface public void loadConversations() { bg(() -> a.event("convs", Sms.conversations(c).toString())); }
    @JavascriptInterface public void loadMessages(String t, String address, int limit) {
        bg(() -> a.event("msgs", Sms.messages(c, Long.parseLong(t), address, limit).toString()));
    }
    @JavascriptInterface public void search(String q) { bg(() -> a.event("found", Sms.search(c, q).toString())); }
    @JavascriptInterface public void loadContacts() { bg(() -> a.event("contacts", Sms.contacts(c).toString())); }
    @JavascriptInterface public String getSims() { try { return Sms.sims(c).toString(); } catch (Exception e) { return "[]"; } }

    @JavascriptInterface public void send(String to, String body, int sim) {
        bg(() -> {
            JSONArray l = new JSONArray(to);
            for (int i = 0; i < l.length(); i++) if (!Sms.send(c, l.getString(i), body, sim)) a.event("toast", JSONObject.quote("SMS non envoyé"));
            MainActivity.changed();
        });
    }
    @JavascriptInterface public void resend(String id, String address, String body, int sim) {
        bg(() -> {
            if (Sms.send(c, address, body, sim)) c.getContentResolver().delete(Sms.one(Long.parseLong(id)), null, null);
            MainActivity.changed();
        });
    }
    @JavascriptInterface public void markRead(String t, String address) {
        bg(() -> {
            long id = Long.parseLong(t);
            Sms.markRead(c, id > 0 ? id : Telephony.Threads.getOrCreateThreadId(c, address));
            Notif.clear(c, address);
            a.event("convs", Sms.conversations(c).toString());
        });
    }
    @JavascriptInterface public void deleteThread(String t) {
        bg(() -> {
            long id = Long.parseLong(t);
            if (id > 0) c.getContentResolver().delete(Sms.ALL, "thread_id = ?", new String[]{String.valueOf(id)});
            MainActivity.changed();
        });
    }
    @JavascriptInterface public void deleteMessage(String id) {
        bg(() -> { c.getContentResolver().delete(Sms.one(Long.parseLong(id)), null, null); MainActivity.changed(); });
    }

    @JavascriptInterface public String getScheduled() { return Schedule.list(c).toString(); }
    @JavascriptInterface public void schedule(String o) { bg(() -> { Schedule.add(c, new JSONObject(o)); a.event("sched", "{}"); }); }
    @JavascriptInterface public void unschedule(double id) { bg(() -> { Schedule.remove(c, (long) id); a.event("sched", "{}"); }); }

    @JavascriptInterface public String getImage(String kind) { return a.image(kind); }
    @JavascriptInterface public void pickImage(String kind) { a.runOnUiThread(() -> a.pick(kind)); }
    @JavascriptInterface public void clearImage(String kind) { a.clearImage(kind); }

    @JavascriptInterface public boolean hasPin() { return Store.hasPin(c); }
    @JavascriptInterface public void setPin(String p) { Store.setPin(c, p); }
    @JavascriptInterface public String checkPin(String p) { return Store.checkPin(c, p); }
    @JavascriptInterface public void setSecure(boolean on) { a.runOnUiThread(() -> a.secure(on)); }
    @JavascriptInterface public void setBars(String head, boolean lightHead, String nav, boolean lightNav) { a.runOnUiThread(() -> a.bars(head, lightHead, nav, lightNav)); }
    @JavascriptInterface public void setViewing(String key) { MainActivity.viewing = key; }

    @JavascriptInterface public void copy(String t) { a.runOnUiThread(() -> c.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("SMS", t))); }
    @JavascriptInterface public void share(String t) { a.start(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Partager")); }
    @JavascriptInterface public void dial(String n) { a.start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))); }
    @JavascriptInterface public void openUrl(String u) { if (u.matches("(?i)https?://.+")) a.start(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
    @JavascriptInterface public void vibrate() {
        Vibrator v = c.getSystemService(Vibrator.class);
        if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(12, 70));
    }
    @JavascriptInterface public void openNotificationSettings() {
        a.start(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName()));
    }
    @JavascriptInterface public void exportBackup() { a.runOnUiThread(a::exportBackup); }
    @JavascriptInterface public void importBackup() { a.runOnUiThread(a::importBackup); }
}
