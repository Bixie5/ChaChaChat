package app.doodle.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** "Decline" tapped on the ringing notification: stop ringing and tell the caller, without opening the app. */
public class CallActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent i) {
        final String id = i.getStringExtra("call_id");
        if (id == null) return;
        CallNotifier.cancel(ctx, id);
        final String sig = i.getStringExtra("dsig"), url = i.getStringExtra("durl");
        if (sig == null || sig.isEmpty() || url == null || url.isEmpty()) return;   // group call: nothing to tell the server
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setDoOutput(true);
                String body = "{\"decline\":{\"id\":\"" + id + "\",\"sig\":\"" + sig + "\"}}";
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
                c.getResponseCode(); c.disconnect();
            } catch (Exception ignored) {
            } finally { pr.finish(); }
        }).start();
    }
}
