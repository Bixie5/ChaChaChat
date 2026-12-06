package app.doodle.messenger;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.Person;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Receives the encrypted push, unlocks it with the key stored on this phone
 * (same ECDH P-256 -> AES-256-GCM the web app uses) and shows it.
 */
public class ChaFcmService extends FirebaseMessagingService {

    static final String CHANNEL = "messages";
    static final String STORE = "CapacitorStorage";     // same place the Preferences plugin uses
    static final String HISTORY = "cha_notif";
    private boolean senderMuted = false;
    private JSONArray mutedList = null;
    private String lastG = "", lastGn = "";

    @Override
    public void onNewToken(String token) {
        getSharedPreferences(STORE, MODE_PRIVATE).edit().putString("fcm_token", token).apply();
    }

    @Override
    public void onMessageReceived(RemoteMessage rm) {
        Map<String, String> d = rm.getData();
        if (d == null) return;
        senderMuted = false; mutedList = null;
        String type = d.get("type");
        if ("call".equals(type) || "call_end".equals(type)) { onCall(d, type); return; }
        if (d.get("sender") == null) return;
        if (MainActivity.inForeground) return;           // app is open: it shows the message itself

        String sender = d.get("sender");
        String name = d.get("name") != null ? d.get("name") : "someone";
        // per-chat settings saved by the app: muted chats + nicknames
        try {
            JSONObject snap = new JSONObject(getSharedPreferences(STORE, MODE_PRIVATE).getString("dm_backup", "{}"));
            JSONArray mu = new JSONArray(snap.optString("dm_muted", "[]"));
            for (int i = 0; i < mu.length(); i++) if (sender.equals(mu.optString(i))) senderMuted = true;
            mutedList = mu;
            String nick = new JSONObject(snap.optString("dm_nick", "{}")).optString(sender, "");
            if (!nick.isEmpty()) name = nick;
        } catch (Exception ignored) { }
        String text = "🔒 new message";
        lastG = ""; lastGn = "";
        try {
            String ct = d.get("ct");
            if (ct != null && !ct.isEmpty()) text = decrypt(d.get("px"), d.get("py"), d.get("iv"), ct);
        } catch (Exception e) {
            text = "🔒 new message";
        }
        if (!lastG.isEmpty()) {                          // group message: the group's mute switch decides
            if (mutedList != null) for (int i = 0; i < mutedList.length(); i++) if (("g:" + lastG).equals(mutedList.optString(i))) return;
            if (!lastGn.isEmpty()) name = lastGn + " · " + name;
        } else if (senderMuted) return;
        long when = parseTime(d.get("at"));
        show(this, sender, name, text, when);
    }

    /* ---------- calls ---------- */
    private void onCall(Map<String, String> d, String type) {
        String id = d.get("call_id");
        if (id == null) return;
        String name = d.get("name") != null ? d.get("name") : "someone";
        if ("call".equals(type)) {
            if (MainActivity.inForeground) return;       // the open app shows its own incoming-call screen
            CallNotifier.ring(this, id, d.get("caller"), name, d.get("media"), d.get("who"), "1".equals(d.get("grp")), d.get("dsig"), d.get("durl"));
        } else {
            CallNotifier.cancel(this, id);
            String st = d.get("status");
            boolean answered = d.get("answered") != null && !d.get("answered").isEmpty();
            if (!answered && ("missed".equals(st) || "ended".equals(st) || "busy".equals(st))) {
                CallNotifier.missed(this, id, d.get("caller"), name, d.get("media"));
            }
        }
    }

    /* ---------- crypto: mirrors the WebCrypto code in index.html ---------- */
    private String decrypt(String px, String py, String iv, String ct) throws Exception {
        SharedPreferences sp = getSharedPreferences(STORE, MODE_PRIVATE);
        JSONObject snap = new JSONObject(sp.getString("dm_backup", "{}"));
        JSONObject keys = new JSONObject(snap.getString("dm_keys"));
        JSONObject priv = keys.getJSONObject("priv");

        AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
        ap.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec spec = ap.getParameterSpec(ECParameterSpec.class);
        KeyFactory kf = KeyFactory.getInstance("EC");

        PrivateKey mine = kf.generatePrivate(new ECPrivateKeySpec(num(priv.getString("d")), spec));
        PublicKey theirs = kf.generatePublic(new ECPublicKeySpec(new ECPoint(num(px), num(py)), spec));

        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mine);
        ka.doPhase(theirs, true);
        byte[] secret = ka.generateSecret();             // 32-byte x coordinate = WebCrypto's AES key

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(secret, 0, 32, "AES"),
                new GCMParameterSpec(128, Base64.decode(iv, Base64.DEFAULT)));
        String json = new String(c.doFinal(Base64.decode(ct, Base64.DEFAULT)), StandardCharsets.UTF_8);

        JSONObject p = new JSONObject(json);
        lastG = p.optString("g", ""); lastGn = p.optString("gn", "");
        String t = p.optString("t");
        if ("text".equals(t)) return p.optString("text");
        if ("img".equals(t)) return p.optBoolean("sticker") ? "🏷️ sticker" : "📷 photo";
        if ("voice".equals(t)) return "🎤 voice note";
        return "new message";
    }

    private static BigInteger num(String b64url) {
        return new BigInteger(1, Base64.decode(b64url, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING));
    }

    private static long parseTime(String iso) {
        try {
            String s = iso.replaceAll("\\.\\d+", "").replace("Z", "+00:00");
            if (s.length() > 19 && (s.charAt(19) == '+' || s.charAt(19) == '-')) s = s.substring(0, 22) + s.substring(23);
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s).getTime();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
    }

    /* ---------- notification: one per chat, last few lines, WhatsApp-style ---------- */
    static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("New chat messages");
            ch.enableVibration(true);
            ctx.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    static void show(Context ctx, String sender, String name, String text, long when) {
        ensureChannel(ctx);
        SharedPreferences hp = ctx.getSharedPreferences(HISTORY, MODE_PRIVATE);
        JSONArray lines;
        try { lines = new JSONArray(hp.getString(sender, "[]")); } catch (Exception e) { lines = new JSONArray(); }
        try {
            JSONObject o = new JSONObject();
            o.put("t", text);
            o.put("w", when);
            lines.put(o);
            while (lines.length() > 7) lines.remove(0);
        } catch (Exception ignored) { }
        hp.edit().putString(sender, lines.toString()).apply();

        Person me = new Person.Builder().setName("you").build();
        Person them = new Person.Builder().setName(name).setKey(sender).build();
        NotificationCompat.MessagingStyle style = new NotificationCompat.MessagingStyle(me);
        for (int i = 0; i < lines.length(); i++) {
            JSONObject o = lines.optJSONObject(i);
            if (o != null) style.addMessage(o.optString("t"), o.optLong("w"), them);
        }

        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra("open_peer", sender);
        PendingIntent pi = PendingIntent.getActivity(ctx, sender.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_chat)
                .setColor(0xFF1F1FD1)
                .setStyle(style)
                .setContentTitle(name)
                .setContentText(text)
                .setWhen(when)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi);
        try {
            NotificationManagerCompat.from(ctx).notify(sender.hashCode(), b.build());
        } catch (SecurityException ignored) { }   // notifications not allowed
    }

    static void clearAll(Context ctx) {
        NotificationManagerCompat.from(ctx).cancelAll();
        ctx.getSharedPreferences(HISTORY, MODE_PRIVATE).edit().clear().apply();
    }
}
