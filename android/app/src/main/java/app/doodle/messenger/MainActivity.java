package app.doodle.messenger;

import android.Manifest;
import android.content.Intent;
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
        super.onCreate(savedInstanceState);
        ChaFcmService.ensureChannel(this);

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
        String peer = intent.getStringExtra("open_peer");
        if (peer != null) {
            getSharedPreferences(ChaFcmService.STORE, MODE_PRIVATE).edit().putString("open_peer", peer).apply();
            intent.removeExtra("open_peer");
        }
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
