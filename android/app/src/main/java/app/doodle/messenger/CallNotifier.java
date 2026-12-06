package app.doodle.messenger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.ComponentName;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.Person;

/** Incoming-call screen + ringtone (works with the app closed / phone locked) and missed-call notes. */
public class CallNotifier {

    static final String RING = "calls_ring";
    static final String MISSED = "calls_missed";

    static int notifId(String callId) { return ("call:" + callId).hashCode(); }

    static void ensureChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        NotificationChannel ring = new NotificationChannel(RING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH);
        Uri tone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        ring.setSound(tone, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ring.enableVibration(true);
        ring.setVibrationPattern(new long[]{0, 800, 600, 800, 600});
        ring.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ring);
        nm.createNotificationChannel(new NotificationChannel(MISSED, "Missed calls", NotificationManager.IMPORTANCE_DEFAULT));
    }

    private static PendingIntent open(Context ctx, String callId, String act, String media, int code, boolean grp) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("call_id", callId);
        i.putExtra("call_act", act);
        i.putExtra("call_media", media);
        i.putExtra("call_grp", grp);
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void ring(Context ctx, String callId, String caller, String name, String media) {
        ring(ctx, callId, caller, name, media, null, false);
    }

    static void ring(Context ctx, String callId, String caller, String name, String media, String callerName, boolean grp) {
        ring(ctx, callId, caller, name, media, callerName, grp, null, null);
    }

    /** Decline goes to a broadcast (no app launch); accept / tap open the app straight into the call. */
    private static PendingIntent declineIntent(Context ctx, String callId, String sig, String url, int code) {
        Intent i = new Intent(ctx, CallActionReceiver.class);
        i.putExtra("call_id", callId);
        i.putExtra("dsig", sig);
        i.putExtra("durl", url);
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void ring(Context ctx, String callId, String caller, String name, String media, String callerName, boolean grp, String dsig, String durl) {
        ensureChannels(ctx);
        int base = notifId(callId);
        PendingIntent show = open(ctx, callId, "show", media, base + 1, grp);
        PendingIntent accept = open(ctx, callId, "accept", media, base + 2, grp);
        PendingIntent decline = declineIntent(ctx, callId, dsig, durl, base + 3);
        Person who = new Person.Builder().setName(name).setKey(caller).setImportant(true).build();
        String what = "video".equals(media) ? "incoming video call" : "incoming voice call";
        if (grp) what = (callerName != null ? callerName + " · " : "") + "group " + ("video".equals(media) ? "video" : "voice") + " call";

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, RING)
                .setSmallIcon(R.drawable.ic_stat_chat)
                .setColor(0xFF1F1FD1)
                .setContentTitle(name)
                .setContentText(what)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(false)          // can be swiped away
                .setAutoCancel(false)       // stays until answered, declined or swiped
                .setOnlyAlertOnce(false)
                .setTimeoutAfter(90000)
                .setContentIntent(show)
                .setFullScreenIntent(show, true)
                .addPerson(who);
        Notification n;
        try {
            n = b.setStyle(NotificationCompat.CallStyle.forIncomingCall(who, decline, accept)).build();
        } catch (Exception e) {      // older phones / CallStyle refused: plain buttons instead
            n = b.setStyle(null)
                    .addAction(0, "decline", decline)
                    .addAction(0, "accept", accept).build();
        }
        n.flags |= Notification.FLAG_INSISTENT;      // keep ringing until answered / dismissed
        try { NotificationManagerCompat.from(ctx).notify(notifId(callId), n); } catch (SecurityException ignored) { }
    }

    static void cancel(Context ctx, String callId) {
        NotificationManagerCompat.from(ctx).cancel(notifId(callId));
    }

    static void missed(Context ctx, String callId, String caller, String name, String media) {
        ensureChannels(ctx);
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("open_peer", caller);
        PendingIntent pi = PendingIntent.getActivity(ctx, notifId(callId) + 4, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, MISSED)
                .setSmallIcon(R.drawable.ic_stat_chat)
                .setColor(0xFFD12A1F)
                .setContentTitle("missed " + ("video".equals(media) ? "video" : "voice") + " call")
                .setContentText(name)
                .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
                .setAutoCancel(true)
                .setContentIntent(pi);
        try { NotificationManagerCompat.from(ctx).notify(notifId(callId) + 7, b.build()); } catch (SecurityException ignored) { }
    }
}
