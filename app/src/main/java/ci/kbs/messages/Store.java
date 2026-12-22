package ci.kbs.messages;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Réglages partagés entre l'écran et les récepteurs, et code de la boîte privée. */
final class Store {
    private Store() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kbs", Context.MODE_PRIVATE); }

    static JSONObject state(Context c) {
        try { return new JSONObject(prefs(c).getString("state", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Même règle que keyOf() dans api.js : lettres = expéditeur nommé, sinon 9 derniers chiffres. */
    static String key(String a) {
        if (a == null) return "";
        a = a.trim();
        for (int i = 0; i < a.length(); i++) {
            char x = a.charAt(i);
            if ((x >= 'a' && x <= 'z') || (x >= 'A' && x <= 'Z')) return a.toLowerCase(Locale.ROOT);
        }
        String d = a.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return a;
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    static boolean has(Context c, String list, String key) {
        JSONArray l = state(c).optJSONArray(list);
        if (l != null) for (int i = 0; i < l.length(); i++) if (key.equals(l.optString(i))) return true;
        return false;
    }

    static boolean hasWord(Context c, String body) {
        JSONArray l = state(c).optJSONArray("words");
        String b = body.toLowerCase(Locale.FRENCH);
        if (l != null) for (int i = 0; i < l.length(); i++) {
            String w = l.optString(i).trim().toLowerCase(Locale.FRENCH);
            if (!w.isEmpty() && b.contains(w)) return true;
        }
        return false;
    }

    static boolean hasPin(Context c) { return prefs(c).contains("pin"); }

    static void setPin(Context c, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        prefs(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pin", hash(pin, salt)).putInt("tries", 0).putLong("wait", 0).apply();
    }

    static synchronized String checkPin(Context c, String pin) {
        SharedPreferences p = prefs(c);
        long left = p.getLong("wait", 0) - System.currentTimeMillis();
        if (left > 0 && left <= 300000L) return "wait:" + (left / 1000 + 1);
        byte[] salt = Base64.decode(p.getString("salt", ""), Base64.NO_WRAP);
        boolean ok = MessageDigest.isEqual(hash(pin, salt).getBytes(), p.getString("pin", "").getBytes());
        int tries = ok ? 0 : p.getInt("tries", 0) + 1;
        long wait = !ok && tries >= 5 ? System.currentTimeMillis() + Math.min(300, 30L * (tries - 4)) * 1000 : 0;
        p.edit().putInt("tries", tries).putLong("wait", wait).commit();
        return ok ? "ok" : wait > 0 ? "wait:" + (wait - System.currentTimeMillis()) / 1000 : "no";
    }

    private static String hash(String pin, byte[] salt) {
        try {
            PBEKeySpec s = new PBEKeySpec(pin.toCharArray(), salt, 60000, 256);
            return Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(s).getEncoded(), Base64.NO_WRAP);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
