package com.legacymusic.app;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/* JADX WARN: Classes with same name are omitted:
  /workspace/apk_extract/classes2.dex
 */
/* loaded from: /workspace/apk_extract/classes.dex */
public final class FileChooser extends WebChromeClient {
    public static final int REQ = 4711;
    private static final String TAG = "LMFileChooser";
    private final WeakReference<MainActivity> act;
    private ValueCallback<Uri[]> cb;

    public FileChooser(MainActivity mainActivity) {
        this.act = new WeakReference<>(mainActivity);
    }

    public void cancel() {
        ValueCallback<Uri[]> valueCallback = this.cb;
        this.cb = null;
        if (valueCallback != null) {
            try {
                valueCallback.onReceiveValue(null);
            } catch (Exception e) {
            }
        }
    }

    public void handle(int i, Intent intent) {
        Uri[] uriArr = null;
        Uri[] uriArr2 = null;
        ValueCallback<Uri[]> valueCallback = this.cb;
        this.cb = null;
        if (valueCallback == null) {
            return;
        }
        try {
            if (i == -1 && intent != null) {
                try {
                    ClipData clipData = intent.getClipData();
                    if (clipData != null && clipData.getItemCount() > 0) {
                        uriArr = new Uri[clipData.getItemCount()];
                        for (int i2 = 0; i2 < clipData.getItemCount(); i2++) {
                            uriArr[i2] = clipData.getItemAt(i2).getUri();
                        }
                    } else if (intent.getData() != null) {
                        uriArr = new Uri[]{intent.getData()};
                    }
                    uriArr2 = uriArr;
                } catch (Exception e) {
                    Log.w(TAG, "could not read the picked file", e);
                }
                valueCallback.onReceiveValue(uriArr2);
                return;
            }
            valueCallback.onReceiveValue(uriArr2);
            return;
        } catch (Exception e2) {
            Log.w(TAG, "callback", e2);
            return;
        }
    }

    @Override // android.webkit.WebChromeClient
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> valueCallback, WebChromeClient.FileChooserParams fileChooserParams) {
        if (this.cb != null) {
            try {
                this.cb.onReceiveValue(null);
            } catch (Exception e) {
            }
            this.cb = null;
        }
        this.cb = valueCallback;
        MainActivity mainActivity = this.act.get();
        if (mainActivity == null || mainActivity.isFinishing()) {
            this.cb = null;
            if (valueCallback != null) {
                valueCallback.onReceiveValue(null);
            }
            return false;
        }
        try {
            Intent intent = new Intent("android.intent.action.GET_CONTENT");
            intent.addCategory("android.intent.category.OPENABLE");
            intent.putExtra("android.intent.extra.ALLOW_MULTIPLE", true);
            ArrayList arrayList = new ArrayList();
            String[] acceptTypes = fileChooserParams == null ? null : fileChooserParams.getAcceptTypes();
            if (acceptTypes != null) {
                int length = acceptTypes.length;
                int i = 0;
                while (true) {
                    if (i >= length) {
                        break;
                    }
                    String str = acceptTypes[i];
                    if (str != null) {
                        String trim = str.trim();
                        if (trim.length() == 0) {
                            continue;
                        } else {
                            if (trim.startsWith(".")) {
                                arrayList.clear();
                                arrayList.add("*/*");
                                break;
                            }
                            arrayList.add(trim);
                        }
                    }
                    i++;
                }
            }
            if (arrayList.isEmpty()) {
                arrayList.add("image/*");
                arrayList.add("audio/*");
            }
            if (arrayList.size() == 1) {
                intent.setType((String) arrayList.get(0));
            } else {
                intent.setType("*/*");
                intent.putExtra("android.intent.extra.MIME_TYPES", (String[]) arrayList.toArray(new String[0]));
            }
            mainActivity.startActivityForResult(Intent.createChooser(intent, "Select file"), REQ);
            return true;
        } catch (Exception e2) {
            Log.w(TAG, "could not open the picker", e2);
            this.cb = null;
            if (valueCallback != null) {
                valueCallback.onReceiveValue(null);
            }
            return false;
        }
    }
}
