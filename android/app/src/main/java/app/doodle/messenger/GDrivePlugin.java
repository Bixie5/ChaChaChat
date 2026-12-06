package app.doodle.messenger;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;

import java.util.Collections;

/** Gives the web app a short-lived Google access token for the hidden Drive app folder. */
@CapacitorPlugin(name = "GDrive")
public class GDrivePlugin extends Plugin {

    static final int REQ = 9301;
    static GDrivePlugin self;
    static PluginCall pending;

    @Override
    public void load() { self = this; }

    @PluginMethod
    public void token(PluginCall call) {
        final boolean interactive = Boolean.TRUE.equals(call.getBoolean("interactive", false));
        AuthorizationRequest req = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope("https://www.googleapis.com/auth/drive.appdata")))
                .build();
        Identity.getAuthorizationClient(getActivity()).authorize(req)
                .addOnSuccessListener(r -> {
                    if (r.hasResolution()) {
                        if (!interactive) { call.reject("consent"); return; }
                        pending = call;
                        try {
                            getActivity().startIntentSenderForResult(r.getPendingIntent().getIntentSender(), REQ, null, 0, 0, 0);
                        } catch (IntentSender.SendIntentException e) {
                            pending = null;
                            call.reject("couldn't open Google sign-in");
                        }
                    } else {
                        done(call, r);
                    }
                })
                .addOnFailureListener(e -> call.reject(String.valueOf(e.getMessage())));
    }

    private static void done(PluginCall call, AuthorizationResult r) {
        String t = r.getAccessToken();
        if (t == null) { call.reject("no token"); return; }
        JSObject o = new JSObject();
        o.put("token", t);
        call.resolve(o);
    }

    /** Called from MainActivity.onActivityResult after the Google consent screen. */
    static void onResult(Activity a, int resultCode, Intent data) {
        PluginCall call = pending; pending = null;
        if (call == null) return;
        if (resultCode != Activity.RESULT_OK || data == null) { call.reject("cancelled"); return; }
        try {
            AuthorizationResult r = Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data);
            done(call, r);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }
}
