package app.doodle.messenger;

import android.app.Activity;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.view.WindowManager;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Call audio routing (earpiece / speaker), keep-screen-on, and clearing the ringing notification. */
@CapacitorPlugin(name = "CallAudio")
public class CallPlugin extends Plugin {

    private AudioManager am() { return (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE); }

    private void route(boolean speaker) {
        AudioManager am = am();
        if (Build.VERSION.SDK_INT >= 31) {
            int want = speaker ? AudioDeviceInfo.TYPE_BUILTIN_SPEAKER : AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
            for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                int t = d.getType();
                // a plugged-in / bluetooth headset always wins over the earpiece
                if (!speaker && (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == AudioDeviceInfo.TYPE_USB_HEADSET)) {
                    am.setCommunicationDevice(d);
                    return;
                }
            }
            for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                if (d.getType() == want) { am.setCommunicationDevice(d); return; }
            }
        } else {
            am.setSpeakerphoneOn(speaker);
        }
    }

    @PluginMethod
    public void start(PluginCall call) {
        boolean speaker = Boolean.TRUE.equals(call.getBoolean("speaker", false));
        am().setMode(AudioManager.MODE_IN_COMMUNICATION);
        route(speaker);
        Activity a = getActivity();
        a.runOnUiThread(() -> a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        call.resolve();
    }

    @PluginMethod
    public void speaker(PluginCall call) {
        route(Boolean.TRUE.equals(call.getBoolean("on", false)));
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        AudioManager am = am();
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice(); else am.setSpeakerphoneOn(false);
        am.setMode(AudioManager.MODE_NORMAL);
        Activity a = getActivity();
        a.runOnUiThread(() -> {
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 27) { a.setShowWhenLocked(false); a.setTurnScreenOn(false); }
        });
        call.resolve();
    }

    @PluginMethod
    public void clearRing(PluginCall call) {
        String id = call.getString("id");
        if (id != null) CallNotifier.cancel(getContext(), id);
        call.resolve();
    }
}
