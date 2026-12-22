package ci.kbs.messages;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Lecture, envoi et rangement des SMS dans la base du téléphone. */
final class Sms {
    private Sms() {}
    static final Uri ALL = Telephony.Sms.CONTENT_URI;

    static boolean isDefault(Context c) { return c.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(c)); }
    static boolean can(Context c, String p) { return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    /* ---- contacts ---- */
    static JSONArray contacts(Context c) throws JSONException {
        JSONArray out = new JSONArray();
        if (!can(c, Manifest.permission.READ_CONTACTS)) return out;
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        try (Cursor q = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
            while (q != null && q.moveToNext()) {
                String n = q.getString(0), a = q.getString(1);
                if (n == null || a == null || !seen.add(n + "|" + Store.key(a))) continue;
                out.put(new JSONObject().put("n", n).put("a", a));
            }
        }
        return out;
    }

    static Map<String, String> names(Context c) throws JSONException {
        Map<String, String> m = new HashMap<>();
        JSONArray l = contacts(c);
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.getJSONObject(i);
            String k = Store.key(o.getString("a"));
            if (!m.containsKey(k)) m.put(k, o.getString("n"));
        }
        return m;
    }

    /** Nom du contact, sinon nom donné dans KBS, sinon null. */
    static String nameOf(Context c, String address) {
        try {
            String k = Store.key(address), n = names(c).get(k);
            if (n != null) return n;
            JSONObject own = Store.state(c).optJSONObject("names");
            return own != null && own.has(k) ? own.optString(k) : null;
        } catch (Exception e) { return null; }
    }

    static boolean isContact(Context c, String address) {
        try { return names(c).containsKey(Store.key(address)); } catch (Exception e) { return false; }
    }

    /* ---- lecture ---- */
    static JSONArray conversations(Context c) throws JSONException {
        JSONArray out = new JSONArray();
        if (!can(c, Manifest.permission.READ_SMS)) return out;
        Map<String, String> names = names(c);
        LinkedHashMap<Long, JSONObject> map = new LinkedHashMap<>();
        try (Cursor q = c.getContentResolver().query(ALL,
                new String[]{"thread_id", "address", "body", "date", "read", "type"}, "type != 3", null, "date DESC")) {
            while (q != null && q.moveToNext()) {
                long t = q.getLong(0);
                boolean in = q.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX;
                JSONObject o = map.get(t);
                if (o == null) {
                    String a = q.getString(1);
                    if (a == null) a = "Inconnu";
                    String k = Store.key(a), n = names.get(k), b = q.getString(2);
                    o = new JSONObject().put("t", t).put("k", k).put("a", a).put("n", n == null ? JSONObject.NULL : n)
                            .put("s", b == null ? "" : b).put("d", q.getLong(3)).put("o", in ? 0 : 1).put("u", 0).put("c", 0);
                    map.put(t, o);
                }
                o.put("c", o.getInt("c") + 1);
                if (in && q.getInt(4) == 0) o.put("u", o.getInt("u") + 1);
            }
        }
        for (JSONObject o : map.values()) out.put(o);
        return out;
    }

    static JSONObject messages(Context c, long thread, String address, int limit) throws JSONException {
        JSONObject r = new JSONObject().put("k", Store.key(address)).put("t", 0).put("more", false);
        JSONArray list = new JSONArray();
        r.put("list", list);
        if (!can(c, Manifest.permission.READ_SMS)) return r;
        if (thread <= 0) thread = Telephony.Threads.getOrCreateThreadId(c, address);
        r.put("t", thread);
        List<JSONObject> l = new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(ALL, new String[]{"_id", "body", "date", "type", "status"},
                "thread_id = ? AND type != 3", new String[]{String.valueOf(thread)}, "date DESC")) {
            while (q != null && q.moveToNext()) {
                if (l.size() == limit) { r.put("more", true); break; }
                int type = q.getInt(3), status = q.getInt(4);
                String st = type == Telephony.Sms.MESSAGE_TYPE_INBOX ? "in"
                        : type == Telephony.Sms.MESSAGE_TYPE_FAILED ? "failed"
                        : type == Telephony.Sms.MESSAGE_TYPE_SENT ? (status == Telephony.Sms.STATUS_COMPLETE ? "delivered" : "sent") : "sending";
                String b = q.getString(1);
                l.add(new JSONObject().put("i", q.getLong(0)).put("b", b == null ? "" : b).put("d", q.getLong(2)).put("o", type == 1 ? 0 : 1).put("st", st));
            }
        }
        Collections.reverse(l);
        for (JSONObject o : l) list.put(o);
        return r;
    }

    static JSONArray search(Context c, String text) throws JSONException {
        JSONArray out = new JSONArray();
        if (!can(c, Manifest.permission.READ_SMS)) return out;
        Map<String, String> names = names(c);
        String like = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int n = 0;
        try (Cursor q = c.getContentResolver().query(ALL, new String[]{"thread_id", "address", "body", "date", "type"},
                "type != 3 AND body LIKE ? ESCAPE '\\'", new String[]{like}, "date DESC")) {
            while (q != null && q.moveToNext() && n++ < 120) {
                String a = q.getString(1);
                if (a == null) a = "Inconnu";
                String k = Store.key(a), name = names.get(k);
                out.put(new JSONObject().put("t", q.getLong(0)).put("k", k).put("a", a).put("n", name == null ? JSONObject.NULL : name)
                        .put("s", q.getString(2)).put("d", q.getLong(3)).put("o", q.getInt(4) == 1 ? 0 : 1));
            }
        }
        return out;
    }

    /* ---- modifications (réservées à l'application par défaut) ---- */
    static void markRead(Context c, long thread) {
        if (!isDefault(c) || thread <= 0) return;
        ContentValues v = new ContentValues();
        v.put("read", 1);
        v.put("seen", 1);
        c.getContentResolver().update(ALL, v, "thread_id = ? AND read = 0", new String[]{String.valueOf(thread)});
    }

    static Uri store(Context c, String address, String body, long date, long sent, boolean read, int type, int sub) {
        ContentValues v = new ContentValues();
        v.put("address", address);
        v.put("body", body);
        v.put("date", date);
        if (sent > 0) v.put("date_sent", sent);
        v.put("read", read ? 1 : 0);
        v.put("seen", read ? 1 : 0);
        v.put("type", type);
        if (sub > 0) v.put("sub_id", sub);
        v.put("thread_id", Telephony.Threads.getOrCreateThreadId(c, address));
        return c.getContentResolver().insert(ALL, v);
    }

    static JSONArray sims(Context c) throws JSONException {
        JSONArray out = new JSONArray();
        if (!can(c, Manifest.permission.READ_PHONE_STATE)) return out;
        try {
            List<SubscriptionInfo> l = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (l != null) for (SubscriptionInfo s : l)
                out.put(new JSONObject().put("id", s.getSubscriptionId()).put("n", "SIM " + (s.getSimSlotIndex() + 1) + " · " + s.getDisplayName()));
        } catch (SecurityException ignored) { }
        return out;
    }

    /* ---- envoi ---- */
    /** Range le SMS dans la boîte d'envoi puis le remet au réseau. Renvoie faux si rien n'a pu partir. */
    static boolean send(Context c, String address, String body, int sub) {
        if (!isDefault(c) || address == null || address.trim().isEmpty() || body == null || body.isEmpty()) return false;
        Uri uri = store(c, address, body, System.currentTimeMillis(), 0, true, Telephony.Sms.MESSAGE_TYPE_OUTBOX, sub);
        if (uri == null) return false;
        try {
            SmsManager m = manager(c, sub);
            ArrayList<String> parts = m.divideMessage(body);
            ArrayList<PendingIntent> sent = new ArrayList<>(), got = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                boolean last = i == parts.size() - 1;
                sent.add(status(c, "SENT", uri, i, last, PendingIntent.FLAG_IMMUTABLE));
                // Android ajoute l'accusé de réception à cette intention : elle doit rester modifiable (elle est explicite).
                got.add(last ? status(c, "DELIVERED", uri, i, true, Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0) : null);
            }
            m.sendMultipartTextMessage(address, null, parts, sent, got);
            return true;
        } catch (Exception e) {
            setType(c, uri, Telephony.Sms.MESSAGE_TYPE_FAILED);
            return false;
        }
    }

    private static PendingIntent status(Context c, String action, Uri uri, int part, boolean last, int flag) {
        Intent i = new Intent(c, ActionReceiver.class).setAction(action).setData(Uri.withAppendedPath(uri, String.valueOf(part)))
                .putExtra("uri", uri.toString()).putExtra("last", last);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | flag);
    }

    @SuppressWarnings("deprecation")
    private static SmsManager manager(Context c, int sub) {
        if (sub <= 0) sub = SubscriptionManager.getDefaultSmsSubscriptionId();
        boolean ok = sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager m = c.getSystemService(SmsManager.class);
            return ok ? m.createForSubscriptionId(sub) : m;
        }
        return ok ? SmsManager.getSmsManagerForSubscriptionId(sub) : SmsManager.getDefault();
    }

    static void setType(Context c, Uri uri, int type) {
        ContentValues v = new ContentValues();
        v.put("type", type);
        c.getContentResolver().update(uri, v, null, null);
    }

    static void onSent(Context c, Uri uri, boolean ok, boolean last) {
        if (!ok) { setType(c, uri, Telephony.Sms.MESSAGE_TYPE_FAILED); return; }
        if (!last) return;
        ContentValues v = new ContentValues();
        v.put("type", Telephony.Sms.MESSAGE_TYPE_SENT);
        // Une partie déjà en échec garde l'état « échec ».
        c.getContentResolver().update(uri, v, "type != " + Telephony.Sms.MESSAGE_TYPE_FAILED, null);
    }

    static void onDelivered(Context c, Uri uri, int status) {
        ContentValues v = new ContentValues();
        v.put("status", status == 0 ? Telephony.Sms.STATUS_COMPLETE : status >= 64 ? Telephony.Sms.STATUS_FAILED : Telephony.Sms.STATUS_PENDING);
        c.getContentResolver().update(uri, v, null, null);
    }

    /* ---- sauvegarde ---- */
    static JSONObject backup(Context c) throws JSONException {
        JSONArray l = new JSONArray();
        try (Cursor q = c.getContentResolver().query(ALL, new String[]{"address", "body", "date", "date_sent", "read", "type"}, "type IN (1,2)", null, "date ASC")) {
            while (q != null && q.moveToNext()) {
                if (q.getString(0) == null || q.getString(1) == null) continue;
                l.put(new JSONObject().put("a", q.getString(0)).put("b", q.getString(1)).put("d", q.getLong(2)).put("s", q.getLong(3)).put("r", q.getInt(4)).put("t", q.getInt(5)));
            }
        }
        return new JSONObject().put("app", "KBS Messages").put("version", 1).put("state", Store.state(c)).put("sms", l);
    }

    static int restore(Context c, JSONObject o) throws JSONException {
        if (!"KBS Messages".equals(o.optString("app"))) throw new JSONException("format");
        JSONArray l = o.getJSONArray("sms");
        ContentResolver r = c.getContentResolver();
        java.util.HashSet<String> have = new java.util.HashSet<>();
        try (Cursor q = r.query(ALL, new String[]{"address", "date", "body"}, null, null, null)) {
            while (q != null && q.moveToNext()) have.add(Store.key(q.getString(0)) + "|" + q.getLong(1) + "|" + q.getString(2));
        }
        int n = 0;
        for (int i = 0; i < l.length(); i++) {
            JSONObject m = l.getJSONObject(i);
            int type = m.getInt("t");
            if (type != 1 && type != 2) continue;
            if (!have.add(Store.key(m.getString("a")) + "|" + m.getLong("d") + "|" + m.getString("b"))) continue;
            if (store(c, m.getString("a"), m.getString("b"), m.getLong("d"), m.optLong("s"), m.optInt("r", 1) == 1, type, 0) != null) n++;
        }
        JSONObject s = o.optJSONObject("state");
        if (s != null) Store.prefs(c).edit().putString("state", s.toString()).commit();
        return n;
    }

    static Uri one(long id) { return ContentUris.withAppendedId(ALL, id); }
    static final int OK = Activity.RESULT_OK;
}
