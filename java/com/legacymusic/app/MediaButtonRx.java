package com.legacymusic.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.KeyEvent;

/* loaded from: /workspace/apk_extract/classes.dex */
public final class MediaButtonRx extends BroadcastReceiver {
    private static final String TAG = "LMMediaButton";

    @Override // android.content.BroadcastReceiver
    public void onReceive(Context context, Intent intent) {
        KeyEvent keyEvent;
        String str;
        if (context == null || intent == null) {
            return;
        }
        try {
            if ("android.intent.action.MEDIA_BUTTON".equals(intent.getAction()) && (keyEvent = (KeyEvent) intent.getParcelableExtra("android.intent.extra.KEY_EVENT")) != null && keyEvent.getAction() == 0) {
                switch (keyEvent.getKeyCode()) {
                    case 79:
                    case 85:
                        str = "toggle";
                        break;
                    case 86:
                        str = "pause";
                        break;
                    case 87:
                        str = "next";
                        break;
                    case 88:
                        str = "prev";
                        break;
                    case 126:
                        str = "play";
                        break;
                    case 127:
                        str = "pause";
                        break;
                    default:
                        str = null;
                        break;
                }
                if (str != null) {
                    Log.i(TAG, "media button -> " + str);
                    PlaybackService.sendCmd(context, str);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "media button failed", e);
        }
    }
}
