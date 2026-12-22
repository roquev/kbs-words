package ci.kbs.messages;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** SMS programmés : {id, a:[numéros], b:texte, w:heure, r:répétition, s:SIM, w0:première heure}. */
final class Schedule {
    private Schedule() {}
    private static final long LATE = 6 * 3600_000L;

    static synchronized JSONArray list(Context c) {
        try { return new JSONArray(Store.prefs(c).getString("sched", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }
    private static void put(Context c, JSONArray l) { Store.prefs(c).edit().putString("sched", l.toString()).commit(); arm(c); }

    static synchronized void add(Context c, JSONObject o) throws JSONException {
        JSONArray l = list(c);
        o.put("id", System.currentTimeMillis()).put("w0", o.getLong("w")).put("n", 0);
        l.put(o);
        put(c, l);
    }

    static synchronized void remove(Context c, long id) {
        JSONArray l = list(c), k = new JSONArray();
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i).optLong("id") != id) k.put(l.optJSONObject(i));
        put(c, k);
    }

    /** Une seule alarme, réglée sur l'échéance la plus proche. */
    static synchronized void arm(Context c) {
        JSONArray l = list(c);
        long next = Long.MAX_VALUE;
        for (int i = 0; i < l.length(); i++) next = Math.min(next, l.optJSONObject(i).optLong("w", Long.MAX_VALUE));
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, ActionReceiver.class).setAction("DUE"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(p);
        if (next == Long.MAX_VALUE) return;
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
    }

    static void fire(Context c) {
        List<JSONObject> due = new ArrayList<>();
        long now = System.currentTimeMillis();
        synchronized (Schedule.class) {
            JSONArray l = list(c), keep = new JSONArray();
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.optJSONObject(i);
                if (o.optLong("w") > now) { keep.put(o); continue; }
                try {
                    due.add(new JSONObject(o.toString()));
                    if (!o.optString("r").isEmpty()) { advance(o, now); keep.put(o); }
                } catch (JSONException ignored) { }
            }
            put(c, keep); // enregistré avant l'envoi : jamais de double envoi
        }
        for (JSONObject o : due) {
            JSONArray to = o.optJSONArray("a");
            String body = o.optString("b");
            if (now - o.optLong("w") > LATE) {
                Notif.info(c, "SMS programmé non envoyé", "Le téléphone était éteint à l’heure prévue. Message : " + body);
                continue;
            }
            int ok = 0, n = to == null ? 0 : to.length();
            for (int i = 0; i < n; i++) if (Sms.send(c, to.optString(i), body, o.optInt("s"))) ok++;
            Notif.info(c, ok == n ? "SMS programmé envoyé" : "SMS programmé non envoyé", ok == n ? body : "Vérifiez que KBS Messages est l’application SMS par défaut. Message : " + body);
        }
    }

    /** Calcul depuis la première date : un envoi du 31 revient au 31 après un mois court. */
    private static void advance(JSONObject o, long now) throws JSONException {
        long base = o.optLong("w0", o.getLong("w")), w;
        int n = o.optInt("n");
        String r = o.optString("r");
        int field = r.equals("day") ? Calendar.DAY_OF_YEAR : r.equals("week") ? Calendar.WEEK_OF_YEAR : r.equals("year") ? Calendar.YEAR : Calendar.MONTH;
        do {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(base);
            k.add(field, ++n);
            w = k.getTimeInMillis();
        } while (w <= now);
        o.put("w", w).put("n", n);
    }
}
