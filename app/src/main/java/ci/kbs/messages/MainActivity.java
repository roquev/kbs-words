package ci.kbs.messages;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Telephony;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/** Écran unique : affiche l'interface de assets/ et la relie au téléphone. */
public class MainActivity extends Activity {
    private static final int ROLE = 1, PICK = 2, EXPORT = 3, IMPORT = 4, PERMS = 5;
    private static WeakReference<MainActivity> live = new WeakReference<>(null);
    static volatile String viewing = "";
    private static volatile boolean front;

    private WebView web;
    private Bridge bridge;
    private boolean ready, asked;
    private String picking = "logo";

    static boolean isShowing(String key) { return front && key.equals(viewing); }
    static void changed() { MainActivity a = live.get(); if (a != null) a.event("changed", "{}"); }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        live = new WeakReference<>(this);
        Notif.channels(this);
        if (saved != null) picking = saved.getString("picking", "logo");
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.velours));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100); // la taille se règle dans Style > Police
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; } // jamais de page externe ici
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                // Sans ceci, Android ferme toute l'application quand le moteur d'affichage s'arrête.
                Log.e("KBS", "Moteur d'affichage arrêté, plantage : " + d.didCrash());
                ready = false;
                recreate();
                return true;
            }
        });
        bridge = new Bridge(this);
        web.addJavascriptInterface(bridge, "KBSNative");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        Schedule.arm(getApplicationContext());
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("picking", picking); }
    @Override protected void onResume() { super.onResume(); front = true; web.onResume(); if (ready) { event("default", String.valueOf(Sms.isDefault(this))); event("changed", "{}"); } }
    @Override protected void onPause() { front = false; web.evaluateJavascript("window.KBSApp && KBSApp.pause && KBSApp.pause()", null); web.onPause(); super.onPause(); }
    @Override protected void onDestroy() {
        if (live.get() == this) live.clear();
        bridge.close();
        web.destroy();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); if (ready) route(i); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        web.evaluateJavascript("KBSApp.back()", v -> { if (!"true".equals(v)) moveTaskToBack(true); });
    }

    void event(String type, String json) {
        runOnUiThread(() -> { if (!isDestroyed()) web.evaluateJavascript("KBSApp.onEvent(" + JSONObject.quote(type) + "," + json + ")", null); });
    }

    void onReady() {
        ready = true;
        route(getIntent());
        if (!asked) { asked = true; if (Sms.isDefault(this)) askPermissions(); else askDefault(); }
    }

    /* ---- ouverture depuis une notification, les contacts ou un partage ---- */
    static List<String> numbers(Uri u) {
        List<String> l = new ArrayList<>();
        String s = u.getSchemeSpecificPart();
        if (s == null) return l;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        for (String x : s.split("[;,]")) { x = x.replace("//", "").trim(); if (!x.isEmpty()) l.add(x); }
        return l;
    }

    private void route(Intent i) {
        if (i == null || i.getAction() == null || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        String a = i.getStringExtra("address"), body = null, act = i.getAction();
        Uri d = i.getData();
        if (Intent.ACTION_SENDTO.equals(act) || Intent.ACTION_SEND.equals(act)) {
            body = i.getStringExtra("sms_body");
            if (body == null) body = i.getStringExtra(Intent.EXTRA_TEXT);
            if (d != null) {
                List<String> n = numbers(d);
                a = n.isEmpty() ? null : n.get(0);
                if (body == null) {
                    String s = d.toString();
                    int p = s.indexOf("body=");
                    if (p > 0) { s = s.substring(p + 5); int e = s.indexOf('&'); body = Uri.decode(e >= 0 ? s.substring(0, e) : s); }
                }
            }
        } else if (!"OPEN".equals(act) || a == null) return;
        setIntent(new Intent());
        try {
            JSONObject o = new JSONObject();
            if (a != null) o.put("a", a);
            if (body != null) o.put("b", body);
            event("open", o.toString());
        } catch (Exception ignored) { }
    }

    /* ---- application par défaut et permissions ---- */
    void askDefault() {
        if (Sms.isDefault(this)) { askPermissions(); return; }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager r = getSystemService(RoleManager.class);
                if (r.isRoleAvailable(RoleManager.ROLE_SMS)) startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_SMS), ROLE);
            } else {
                startActivityForResult(new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName()), ROLE);
            }
        } catch (Exception e) { toast("Ouvrez Réglages > Applications par défaut > SMS"); }
    }

    private void askPermissions() {
        List<String> p = new ArrayList<>();
        p.add(Manifest.permission.READ_SMS);
        p.add(Manifest.permission.SEND_SMS);
        p.add(Manifest.permission.RECEIVE_SMS);
        p.add(Manifest.permission.READ_CONTACTS);
        p.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS);
        p.removeIf(x -> Sms.can(this, x));
        if (!p.isEmpty()) requestPermissions(p.toArray(new String[0]), PERMS);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { event("default", String.valueOf(Sms.isDefault(this))); }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == ROLE) {
            event("default", String.valueOf(Sms.isDefault(this)));
            if (Sms.isDefault(this)) askPermissions();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        if (code == PICK) { String kind = picking; bridge.bg(() -> saveImage(kind, u)); }
        if (code == EXPORT) bridge.bg(() -> {
            byte[] b = Sms.backup(getApplicationContext()).toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) { o.write(b); }
            event("toast", JSONObject.quote("Sauvegarde terminée"));
        });
        if (code == IMPORT) bridge.bg(() -> {
            if (!Sms.isDefault(this)) { event("toast", JSONObject.quote("Activez d’abord KBS Messages par défaut")); return; }
            event("toast", JSONObject.quote("Restauration en cours…"));
            int n;
            try (InputStream in = getContentResolver().openInputStream(u)) { n = Sms.restore(getApplicationContext(), new JSONObject(new String(read(in), StandardCharsets.UTF_8))); }
            toast(n + " SMS restaurés");
            event("restored", "{}");
        });
    }

    /* ---- images : logo et fond ---- */
    void pick(String kind) {
        if (!kind.equals("logo") && !kind.equals("wall")) return;
        picking = kind;
        startSafe(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PICK);
    }

    private File file(String kind) { return new File(getFilesDir(), "logo".equals(kind) ? "logo.png" : "wall.jpg"); }

    private void saveImage(String kind, Uri u) throws Exception {
        boolean logo = "logo".equals(kind);
        int max = logo ? 320 : 1400;
        Bitmap b;
        if (Build.VERSION.SDK_INT >= 28) {
            b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (d, info, src) -> {
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                float k = Math.min(1f, max / (float) Math.max(info.getSize().getWidth(), info.getSize().getHeight()));
                d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * k)), Math.max(1, Math.round(info.getSize().getHeight() * k)));
            });
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / max)));
            o.inJustDecodeBounds = false;
            try (InputStream in = getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
        }
        if (b == null) throw new Exception("image");
        try (FileOutputStream o = new FileOutputStream(file(kind))) { b.compress(logo ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 84, o); }
        cache.remove(kind);
        event("image", new JSONObject().put("k", kind).toString());
    }

    private final java.util.concurrent.ConcurrentHashMap<String, String> cache = new java.util.concurrent.ConcurrentHashMap<>();
    String image(String kind) {
        String v = cache.get(kind);
        if (v != null) return v;
        File f = file(kind);
        v = "";
        if (f.exists()) try (InputStream in = new FileInputStream(f)) {
            v = "data:image/" + ("logo".equals(kind) ? "png" : "jpeg") + ";base64," + Base64.encodeToString(read(in), Base64.NO_WRAP);
        } catch (Exception ignored) { }
        cache.put(kind, v);
        return v;
    }
    void clearImage(String kind) { file(kind).delete(); cache.remove(kind); event("image", "{\"k\":\"" + ("logo".equals(kind) ? "logo" : "wall") + "\"}"); }

    private static byte[] read(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }

    /* ---- divers ---- */
    void exportBackup() {
        String name = "KBS-SMS-" + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".json";
        startSafe(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, name), EXPORT);
    }
    void importBackup() { startSafe(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT); }
    private void startSafe(Intent i, int code) { try { startActivityForResult(i, code); } catch (Exception e) { toast("Aucune application pour cette action"); } }
    void start(Intent i) { runOnUiThread(() -> { try { startActivity(i); } catch (Exception e) { toast("Aucune application pour cette action"); } }); }
    private void toast(String t) { runOnUiThread(() -> Toast.makeText(this, t, Toast.LENGTH_LONG).show()); }

    void secure(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    @SuppressWarnings("deprecation")
    void bars(String head, boolean lightHead, String nav, boolean lightNav) {
        getWindow().setStatusBarColor(Color.parseColor(head));
        getWindow().setNavigationBarColor(Color.parseColor(nav));
        getWindow().getDecorView().setSystemUiVisibility((lightHead ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0) | (lightNav ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
    }
}
