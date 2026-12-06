package app.doodle.messenger;

import android.Manifest;
import android.app.NotificationManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.getcapacitor.BridgeActivity;
import com.google.firebase.messaging.FirebaseMessaging;

public class MainActivity extends BridgeActivity {

    static volatile boolean inForeground = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(CallPlugin.class);
        registerPlugin(GDrivePlugin.class);
        super.onCreate(savedInstanceState);
        // the app is drawn in dp; phone-wide font-size settings must not stretch the layout
        try { getBridge().getWebView().getSettings().setTextZoom(100); } catch (Exception ignored) { }
        ChaFcmService.ensureChannel(this);
        CallNotifier.ensureChannels(this);

        if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 41);
        }

        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    getSharedPreferences(ChaFcmService.STORE, MODE_PRIVATE).edit()
                            .putString("fcm_token", task.getResult()).apply();
                }
            });
        } catch (Exception ignored) { }    // built without google-services.json: no push

        handleOpen(getIntent());
        askFullScreenCalls();
    }

    /** Android 14+: showing a call over the lock screen is off by default until the user allows it. */
    private void askFullScreenCalls() {
        if (Build.VERSION.SDK_INT < 34) return;
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm.canUseFullScreenIntent()) return;
            android.content.SharedPreferences sp = getSharedPreferences(ChaFcmService.STORE, MODE_PRIVATE);
            if (sp.getBoolean("fsi_asked", false)) return;
            sp.edit().putBoolean("fsi_asked", true).apply();
            new AlertDialog.Builder(this)
                    .setTitle("Show calls on the lock screen?")
                    .setMessage("To pop up incoming calls full screen when your phone is locked, allow \"full screen notifications\" for ChaChaChat on the next screen.")
                    .setPositiveButton("Open settings", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName())));
                        } catch (Exception ignored) { }
                    })
                    .setNegativeButton("Not now", null)
                    .show();
        } catch (Exception ignored) { }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpen(intent);
    }

    /** Notification tapped: leave the chat id for the web app to open. */
    private void handleOpen(Intent intent) {
        if (intent == null) return;
        String callId = intent.getStringExtra("call_id");
        if (callId != null) {
            String act = intent.getStringExtra("call_act");
            try {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", callId);
                o.put("act", act);
                o.put("grp", intent.getBooleanExtra("call_grp", false));
                o.put("at", System.currentTimeMillis());
                getSharedPreferences(ChaFcmService.STORE, MODE_PRIVATE).edit().putString("call_action", o.toString()).apply();
            } catch (Exception ignored) { }
            if (!"show".equals(act)) CallNotifier.cancel(this, callId);
            if (!"decline".equals(act) && Build.VERSION.SDK_INT >= 27) {   // show over the lock screen
                setShowWhenLocked(true);
                setTurnScreenOn(true);
            }
            intent.removeExtra("call_id");
        }
        String peer = intent.getStringExtra("open_peer");
        if (peer != null) {
            getSharedPreferences(ChaFcmService.STORE, MODE_PRIVATE).edit().putString("open_peer", peer).apply();
            intent.removeExtra("open_peer");
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == GDrivePlugin.REQ) { GDrivePlugin.onResult(this, resultCode, data); return; }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onResume() {
        super.onResume();
        inForeground = true;
        ChaFcmService.clearAll(this);
    }

    @Override
    public void onPause() {
        inForeground = false;
        super.onPause();
    }
}
