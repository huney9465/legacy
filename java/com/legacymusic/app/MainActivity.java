package com.legacymusic.app;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.webkit.ProxyConfig;
import androidx.webkit.WebViewAssetLoader;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONObject;

/* JADX WARN: Classes with same name are omitted:
  /workspace/apk_extract/classes2.dex
 */
/* loaded from: /workspace/apk_extract/classes.dex */
public final class MainActivity extends AppCompatActivity {
    private static final String HOME = "https://appassets.androidplatform.net/index.html";
    private static final String SERVER = "https://musicbot.legacycloud.fun";
    private static final String TAG = "LMMain";
    private static MainActivity sAct;
    private static Context sApp;
    private static boolean sLoaded;
    private static WebViewAssetLoader sLoader;
    private static boolean sPlayReq;
    private static String sToken;
    private static String[] sListen;   // {id, title, artist, "1" = open the album}   // v25.16: legacymusic://listen?id=..&t=..&a=.. (Discord / website 'Play on Legacy Music' link)
    private static WebView sWeb;
    private FileChooser chooser;
    private String[] pendingUpdate;
    private UpdateDone updateDone;
    private static final Pattern TOKEN_RE = Pattern.compile("^[A-Za-z0-9_.\\-]{20,2000}$");
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ArrayDeque<String> sCmdQ = new ArrayDeque<>();

    /* JADX WARN: Classes with same name are omitted:
      /workspace/apk_extract/classes2.dex
     */
    public static final class Bridge {
        @JavascriptInterface
        public void announce(String str, String str2) {
            Context context = MainActivity.sApp != null ? MainActivity.sApp : MainActivity.sAct != null ? MainActivity.sAct : null;
            if (context != null) {
                Announcer.post(context, str, str2);
            }
        }

        @JavascriptInterface
        public String base() {
            return "https://musicbot.legacycloud.fun";
        }

        @JavascriptInterface
        public void login(final String str) {
            final MainActivity mainActivity;
            if (str == null || !str.startsWith("https://musicbot.legacycloud.fun/") || (mainActivity = MainActivity.sAct) == null) {
                return;
            }
            mainActivity.runOnUiThread(new Runnable() { // from class: com.legacymusic.app.MainActivity.Bridge.1
                @Override // java.lang.Runnable
                public void run() {
                    mainActivity.openTab(str);
                }
            });
        }

        @JavascriptInterface
        public void nowPlaying(String str, String str2, boolean z, String str3) {
            Context context = MainActivity.sApp != null ? MainActivity.sApp : MainActivity.sAct != null ? MainActivity.sAct : null;
            if (context == null) {
                return;
            }
            if (str == null) {
                str = "";
            }
            if (str2 == null) {
                str2 = "";
            }
            if (str3 == null) {
                str3 = "";
            }
            PlaybackService.update(context, str, str2, z, str3);
        }

        @JavascriptInterface
        public void open(final String str) {
            if (str == null) {
                return;
            }
            final MainActivity mainActivity = MainActivity.sAct;
            if (mainActivity != null) {
                mainActivity.runOnUiThread(new Runnable() { // from class: com.legacymusic.app.MainActivity.Bridge.2
                    @Override // java.lang.Runnable
                    public void run() {
                        mainActivity.openExternal(str);
                    }
                });
                return;
            }
            try {
                Uri parse = Uri.parse(str);
                String scheme = parse.getScheme();
                if ((ProxyConfig.MATCH_HTTPS.equals(scheme) || ProxyConfig.MATCH_HTTP.equals(scheme)) && MainActivity.sApp != null) {
                    MainActivity.sApp.startActivity(new Intent("android.intent.action.VIEW", parse).addFlags(268435456));
                }
            } catch (Exception e) {
                Log.w(MainActivity.TAG, "open (no activity)", e);
            }
        }

        /* ───── v27: native ExoPlayer (see PlaybackService). Only the app's own server may be streamed. ───── */
        private static boolean okUrl(String u) {
            return u != null && u.startsWith("https://musicbot.legacycloud.fun/");
        }

        private static Context pctx() {
            return MainActivity.sApp != null ? MainActivity.sApp : MainActivity.sAct;
        }

        @JavascriptInterface
        public boolean plOk() {
            return true;
        }

        @JavascriptInterface
        public void plLoad(String url, double startMs, boolean adopt) {
            if (okUrl(url)) {
                PlaybackService.pl(pctx(), adopt ? "adopt" : "load", url, startMs);
            }
        }

        @JavascriptInterface
        public void plNext(String url) {
            if (url == null || url.length() == 0) {
                PlaybackService.pl(pctx(), "next", "", 0);
                return;
            }
            String[] parts = url.split("\n");   // several songs, one url per line
            StringBuilder ok = new StringBuilder();
            for (int i = 0; i < parts.length && i < 6; i++) {
                if (okUrl(parts[i])) {
                    if (ok.length() > 0) {
                        ok.append('\n');
                    }
                    ok.append(parts[i]);
                }
            }
            PlaybackService.pl(pctx(), "next", ok.toString(), 0);
        }

        @JavascriptInterface
        public void plPlay() {
            PlaybackService.pl(pctx(), "play", "", 0);
        }

        @JavascriptInterface
        public void plPause() {
            PlaybackService.pl(pctx(), "pause", "", 0);
        }

        @JavascriptInterface
        public void plSeek(double ms) {
            PlaybackService.pl(pctx(), "seek", "", ms);
        }

        @JavascriptInterface
        public void plVol(double v) {
            PlaybackService.pl(pctx(), "vol", "", v);
        }

        @JavascriptInterface
        public void plFx(int bass, int pct, int clear, int level) {
            PlaybackService.pl(pctx(), "fx", bass + "," + pct + "," + clear + "," + level, 0);
        }

        @JavascriptInterface
        public void plRate(double r) {
            PlaybackService.pl(pctx(), "rate", "", r);
        }

        @JavascriptInterface
        public void plStop() {
            PlaybackService.pl(pctx(), "stop", "", 0);
        }

        @JavascriptInterface
        public String plPoll() {
            return PlaybackService.poll();
        }

        @JavascriptInterface
        public void update(final String str, final String str2) {
            final MainActivity mainActivity;
            if (str == null || !str.startsWith("https://musicbot.legacycloud.fun/download/app.apk") || (mainActivity = MainActivity.sAct) == null) {
                return;
            }
            mainActivity.runOnUiThread(new Runnable() { // from class: com.legacymusic.app.MainActivity.Bridge.3
                @Override // java.lang.Runnable
                public void run() {
                    mainActivity.downloadUpdate(str, str2 == null ? "" : str2);
                }
            });
        }
    }

    private static final class Client extends WebViewClient {
        private Client() {
        }

        @Override // android.webkit.WebViewClient
        public void onPageFinished(WebView webView, String str) {
            boolean unused = MainActivity.sLoaded = true;
            MainActivity mainActivity = MainActivity.sAct;
            if (mainActivity != null) {
                mainActivity.deliverToken();
                mainActivity.deliverListen();
            }
            MainActivity.flushCmd();
            MainActivity.deliverPlay();
        }

        @Override // android.webkit.WebViewClient
        public boolean onRenderProcessGone(WebView webView, RenderProcessGoneDetail renderProcessGoneDetail) {
            Log.e(MainActivity.TAG, "WebView renderer gone (crashed=" + (renderProcessGoneDetail != null && renderProcessGoneDetail.didCrash()) + ") - rebuilding");
            if (webView != null) {
                try {
                    if (webView.getParent() instanceof ViewGroup) {
                        ((ViewGroup) webView.getParent()).removeView(webView);
                    }
                    webView.destroy();
                } catch (Exception e) {
                    Log.w(MainActivity.TAG, "kill dead webview", e);
                }
            }
            if (MainActivity.sWeb == webView) {
                WebView unused = MainActivity.sWeb = null;
                boolean unused2 = MainActivity.sLoaded = false;
            }
            MainActivity mainActivity = MainActivity.sAct;
            if (mainActivity != null && !mainActivity.isFinishing()) {
                try {
                    mainActivity.buildWeb();
                    mainActivity.chooser = new FileChooser(mainActivity);
                    MainActivity.sWeb.setWebChromeClient(mainActivity.chooser);
                    mainActivity.attach();
                    MainActivity.sWeb.loadUrl(MainActivity.HOME);
                } catch (Exception e2) {
                    Log.e(MainActivity.TAG, "could not rebuild WebView", e2);
                }
            }
            return true;
        }

        @Override // android.webkit.WebViewClient
        public WebResourceResponse shouldInterceptRequest(WebView webView, WebResourceRequest webResourceRequest) {
            try {
                if (MainActivity.sLoader != null && webResourceRequest != null) {
                    return MainActivity.sLoader.shouldInterceptRequest(webResourceRequest.getUrl());
                }
            } catch (Exception e) {
                Log.w(MainActivity.TAG, "intercept", e);
            }
            return null;
        }

        @Override // android.webkit.WebViewClient
        public boolean shouldOverrideUrlLoading(WebView webView, WebResourceRequest webResourceRequest) {
            if (webResourceRequest == null) {
                return false;
            }
            try {
                if (webResourceRequest.getUrl() == null || WebViewAssetLoader.DEFAULT_DOMAIN.equals(webResourceRequest.getUrl().getHost())) {
                    return false;
                }
                MainActivity mainActivity = MainActivity.sAct;
                if (mainActivity != null) {
                    mainActivity.openExternal(webResourceRequest.getUrl().toString());
                }
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    private final class UpdateDone extends BroadcastReceiver {
        private final File file;
        private final long id;
        private final String sha;

        UpdateDone(long j, File file, String str) {
            this.id = j;
            this.file = file;
            this.sha = str;
        }

        @Override // android.content.BroadcastReceiver
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            try {
                if (intent.getLongExtra("extra_download_id", -1L) == this.id) {
                    try {
                        MainActivity.this.unregisterReceiver(this);
                    } catch (Exception e) {
                    }
                    MainActivity.this.updateDone = null;
                    if (!this.file.exists() || this.file.length() < 100000) {
                        MainActivity.this.js("toast && toast('Update download failed')");
                    } else {
                        final String lowerCase = this.sha == null ? "" : this.sha.trim().toLowerCase(Locale.US);
                        new Thread(new Runnable() { // from class: com.legacymusic.app.MainActivity.UpdateDone.1
                            @Override // java.lang.Runnable
                            public void run() {
                                final String sha256Of = MainActivity.this.sha256Of(UpdateDone.this.file);
                                MainActivity.UI.post(new Runnable() { // from class: com.legacymusic.app.MainActivity.UpdateDone.1.1
                                    @Override // java.lang.Runnable
                                    public void run() {
                                        if (lowerCase.length() > 0 && !lowerCase.equals(sha256Of)) {
                                            MainActivity.this.js("toast && toast('Update file is corrupt - try again')");
                                            return;
                                        }
                                        try {
                                            MainActivity.this.startActivity(new Intent("android.intent.action.VIEW").setDataAndType(FileProvider.getUriForFile(MainActivity.this, MainActivity.this.getPackageName() + ".fileprovider", UpdateDone.this.file), "application/vnd.android.package-archive").addFlags(268435457));
                                        } catch (Exception e2) {
                                            Log.w(MainActivity.TAG, "install update", e2);
                                        }
                                    }
                                });
                            }
                        }, "lm-sha").start();
                    }
                }
            } catch (Exception e2) {
                Log.w(MainActivity.TAG, "UpdateDone", e2);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void attach() {
        if (sWeb == null) {
            return;
        }
        try {
            if (sWeb.getParent() instanceof ViewGroup) {
                ((ViewGroup) sWeb.getParent()).removeView(sWeb);
            }
        } catch (Exception e) {
            Log.w(TAG, "detach old parent", e);
        }
        setContentView(sWeb);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void buildWeb() {
        WebView webView = new WebView(getApplicationContext());
        sWeb = webView;
        if (sLoader == null) {
            sLoader = new WebViewAssetLoader.Builder().setDomain(WebViewAssetLoader.DEFAULT_DOMAIN).addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(getApplicationContext())).build();
        }
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(1);
        settings.setCacheMode(-1);
        settings.setLoadsImagesAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        WebView.setWebContentsDebuggingEnabled(false);
        webView.setBackgroundColor(-16313573);
        webView.setOverScrollMode(2);
        webView.addJavascriptInterface(new Bridge(), "LMNative");
        webView.setWebViewClient(new Client());
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                webView.setRendererPriorityPolicy(2, false);
            } catch (Throwable th) {
                Log.w(TAG, "renderer priority", th);
            }
        }
        sLoaded = false;
    }

    /** v27: the native player has news - the page polls it at once. Never queued: a page that is not loaded just polls by itself later. */
    public static void kick() {
        UI.post(new Runnable() {
            @Override
            public void run() {
                WebView webView = MainActivity.sWeb;
                if (webView == null || !MainActivity.sLoaded) {
                    return;
                }
                try {
                    webView.evaluateJavascript("window.lmCmd && window.lmCmd('auk')", null);
                } catch (Exception e) {
                    Log.w(MainActivity.TAG, "kick", e);
                }
            }
        });
    }

    /** v27: the app was swiped away: destroy the page that was kept alive without a screen (it must not keep running in the background). */
    public static void releaseDetachedWeb() {
        UI.post(new Runnable() {
            @Override
            public void run() {
                if (MainActivity.sAct != null) {
                    return;   // the app is on screen
                }
                WebView webView = MainActivity.sWeb;
                if (webView == null) {
                    return;
                }
                try {
                    if (webView.getParent() instanceof ViewGroup) {
                        ((ViewGroup) webView.getParent()).removeView(webView);
                    }
                    webView.destroy();
                } catch (Throwable e) {
                    Log.w(MainActivity.TAG, "releaseDetachedWeb", e);
                }
                MainActivity.sWeb = null;
                MainActivity.sLoaded = false;
                synchronized (MainActivity.sCmdQ) {
                    MainActivity.sCmdQ.clear();
                }
            }
        });
    }

    public static void deliverCmd(final String str) {
        if (str == null || str.length() == 0) {
            return;
        }
        UI.post(new Runnable() { // from class: com.legacymusic.app.MainActivity.3
            @Override // java.lang.Runnable
            public void run() {
                WebView webView = MainActivity.sWeb;
                if (webView == null || !MainActivity.sLoaded) {
                    synchronized (MainActivity.sCmdQ) {
                        if (MainActivity.sCmdQ.size() < 32) {
                            MainActivity.sCmdQ.add(str);
                        }
                    }
                    return;
                }
                try {
                    webView.evaluateJavascript("window.lmCmd && window.lmCmd(" + JSONObject.quote(str) + ")", null);
                } catch (Exception e) {
                    Log.w(MainActivity.TAG, "deliverCmd", e);
                }
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void deliverPlay() {
        if (sPlayReq && sLoaded) {
            sPlayReq = false;
            MainActivity mainActivity = sAct;
            if (mainActivity != null) {
                mainActivity.js("try{window.LMPlayFromChip&&window.LMPlayFromChip()}catch(e){}");
            } else if (sWeb != null) {
                try {
                    sWeb.evaluateJavascript("try{window.LMPlayFromChip&&window.LMPlayFromChip()}catch(e){}", null);
                } catch (Exception e) {
                }
            }
        }
    }

    public void deliverListen() {
        String[] l = sListen;
        if (l == null || !sLoaded) {
            return;
        }
        sListen = null;
        js("window.lmListen && window.lmListen(" + JSONObject.quote(l[0]) + "," + JSONObject.quote(l[1]) + "," + JSONObject.quote(l[2]) + "," + JSONObject.quote(l.length > 3 ? l[3] : "") + ")");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void deliverToken() {
        String str = sToken;
        if (str == null || !sLoaded) {
            return;
        }
        sToken = null;
        js("window.lmOnToken && window.lmOnToken(" + JSONObject.quote(str) + ")");
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX WARN: Unsupported multi-entry loop pattern (BACK_EDGE: B:36:0x00c2 -> B:33:0x0045). Please report as a decompilation issue!!! */
    public void downloadUpdate(String str, String str2) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            this.pendingUpdate = new String[]{str, str2};
            js("toast && toast('Allow \"Install unknown apps\" for Legacy Music, then come back')");
            try {
                startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + getPackageName())));
                return;
            } catch (Exception e) {
                Log.w(TAG, "unknown-sources screen", e);
                return;
            }
        }
        File externalFilesDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (externalFilesDir != null) {
            File file = new File(externalFilesDir, "LegacyMusic-update.apk");
            if (file.exists() && !file.delete()) {
                Log.w(TAG, "could not delete old apk");
            }
            try {
                DownloadManager downloadManager = (DownloadManager) getSystemService("download");
                if (downloadManager != null) {
                    long enqueue = downloadManager.enqueue(new DownloadManager.Request(Uri.parse(str)).setTitle("Legacy Music update").setNotificationVisibility(1).setDestinationUri(Uri.fromFile(file)));
                    if (this.updateDone != null) {
                        try {
                            unregisterReceiver(this.updateDone);
                        } catch (Exception e2) {
                        }
                    }
                    this.updateDone = new UpdateDone(enqueue, file, str2);
                    IntentFilter intentFilter = new IntentFilter("android.intent.action.DOWNLOAD_COMPLETE");
                    if (Build.VERSION.SDK_INT >= 33) {
                        registerReceiver(this.updateDone, intentFilter, 4);
                    } else {
                        ContextCompat.registerReceiver(this, this.updateDone, intentFilter, 4);
                    }
                }
            } catch (Exception e3) {
                Log.w(TAG, "downloadUpdate", e3);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void flushCmd() {
        UI.post(new Runnable() { // from class: com.legacymusic.app.MainActivity.4
            @Override // java.lang.Runnable
            public void run() {
                String str;
                WebView webView = MainActivity.sWeb;
                if (webView == null || !MainActivity.sLoaded) {
                    return;
                }
                while (true) {
                    synchronized (MainActivity.sCmdQ) {
                        str = (String) MainActivity.sCmdQ.poll();
                    }
                    if (str == null) {
                        return;
                    }
                    try {
                        webView.evaluateJavascript("window.lmCmd && window.lmCmd(" + JSONObject.quote(str) + ")", null);
                    } catch (Exception e) {
                        Log.w(MainActivity.TAG, "flushCmd", e);
                    }
                }
            }
        });
    }

    private void handleIntent(Intent intent, boolean z) {
        String queryParameter;
        if (intent == null) {
            return;
        }
        try {
            if (intent.getBooleanExtra(PlaybackService.EXTRA_PLAY, false)) {
                intent.removeExtra(PlaybackService.EXTRA_PLAY);
                boolean z2 = (intent.getFlags() & 1048576) != 0;
                if (!z || z2) {
                    Log.i(TAG, "play request ignored (re-created / from Recents)");
                } else {
                    sPlayReq = true;
                    deliverPlay();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "play extra", e);
        }
        Uri data = intent.getData();
        if (data != null && "legacymusic".equals(data.getScheme()) && "auth".equals(data.getHost()) && (queryParameter = data.getQueryParameter("token")) != null && TOKEN_RE.matcher(queryParameter).matches()) {
            sToken = queryParameter;
            deliverToken();
        }
        try {
            if (data != null && "legacymusic".equals(data.getScheme()) && "listen".equals(data.getHost())) {
                String lid = data.getQueryParameter("id");
                if (lid != null && lid.matches("^[A-Za-z0-9_-]{11}$")) {
                    String lt = data.getQueryParameter("t");
                    String la = data.getQueryParameter("a");
                    if (lt == null) {
                        lt = "";
                    }
                    if (la == null) {
                        la = "";
                    }
                    if (lt.length() > 200) {
                        lt = lt.substring(0, 200);
                    }
                    if (la.length() > 200) {
                        la = la.substring(0, 200);
                    }
                    String lalb = "1".equals(data.getQueryParameter("alb")) ? "1" : "";
                    sListen = new String[]{lid, lt, la, lalb};
                    deliverListen();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "listen link", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void js(final String str) {
        UI.post(new Runnable() { // from class: com.legacymusic.app.MainActivity.2
            @Override // java.lang.Runnable
            public void run() {
                WebView webView = MainActivity.sWeb;
                if (webView == null) {
                    return;
                }
                try {
                    webView.evaluateJavascript(str, null);
                } catch (Exception e) {
                    Log.w(MainActivity.TAG, "js", e);
                }
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void openExternal(String str) {
        try {
            Uri parse = Uri.parse(str);
            String scheme = parse.getScheme();
            if (ProxyConfig.MATCH_HTTPS.equals(scheme) || ProxyConfig.MATCH_HTTP.equals(scheme)) {
                startActivity(new Intent("android.intent.action.VIEW", parse).addFlags(268435456));
            }
        } catch (Exception e) {
            Log.w(TAG, "openExternal", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void openTab(String str) {
        try {
            new CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(str));
        } catch (Exception e) {
            openExternal(str);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX WARN: Removed duplicated region for block: B:35:0x0065 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public java.lang.String sha256Of(java.io.File file) {
        /* FIX: JADX stub (always threw UnsupportedOperationException) - this ran on a thread after the
           update download finished and crashed the app. Rewritten by hand. */
        java.io.FileInputStream in = null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            in = new java.io.FileInputStream(file);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
            return sb.toString();
        } catch (Throwable t) {
            Log.w(TAG, "sha256Of", t);
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    @Override // androidx.fragment.app.FragmentActivity, androidx.activity.ComponentActivity, android.app.Activity
    protected void onActivityResult(int i, int i2, Intent intent) {
        super.onActivityResult(i, i2, intent);
        if (i != 4711 || this.chooser == null) {
            return;
        }
        this.chooser.handle(i2, intent);
    }

    @Override // androidx.fragment.app.FragmentActivity, androidx.activity.ComponentActivity, androidx.core.app.ComponentActivity, android.app.Activity
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        sAct = this;
        sApp = getApplicationContext();
        try { DiscordPresence.attach(this); } catch (Throwable ignore) { }   // Discord Rich Presence (optional)
        if (sWeb == null) {
            buildWeb();
            if (bundle != null) {
                try {
                    sWeb.restoreState(bundle);
                } catch (Exception e) {
                    Log.w(TAG, "restoreState", e);
                }
            }
        }
        this.chooser = new FileChooser(this);
        sWeb.setWebChromeClient(this.chooser);
        attach();
        if (sWeb.getUrl() == null) {
            sLoaded = false;
            sWeb.loadUrl(HOME);
        } else if (sLoaded) {
            deliverToken();
            deliverListen();
            flushCmd();
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) { // from class: com.legacymusic.app.MainActivity.1
            @Override // androidx.activity.OnBackPressedCallback
            public void handleOnBackPressed() {
                if (MainActivity.sWeb == null || !MainActivity.sWeb.canGoBack()) {
                    MainActivity.this.moveTaskToBack(true);
                } else {
                    MainActivity.sWeb.goBack();
                }
            }
        });
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != 0) {
            try {
                ActivityCompat.requestPermissions(this, new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            } catch (Exception e2) {
                Log.w(TAG, "notification permission", e2);
            }
        }
        handleIntent(getIntent(), bundle == null);
    }

    @Override // androidx.appcompat.app.AppCompatActivity, androidx.fragment.app.FragmentActivity, android.app.Activity
    protected void onDestroy() {
        try { DiscordPresence.detach(this); } catch (Throwable ignore) { }
        if (this.updateDone != null) {
            try {
                unregisterReceiver(this.updateDone);
            } catch (Exception e) {
            }
            this.updateDone = null;
        }
        if (sAct == this) {
            sAct = null;
        }
        boolean isFinishing = isFinishing();
        /* v26 FIX: swiping the app from Recents destroyed the WebView and stopped the service, so
           the music died. If a song is playing the WebView is kept alive (detached, not destroyed)
           and the service keeps running - the song continues, exactly like Spotify / YouTube Music. */
        boolean keepMusic = PlaybackService.isPlaying();   // (back button / home: the song goes on. Swiping the app away is handled by PlaybackService.onTaskRemoved)
        if (isFinishing && !keepMusic) {
            Log.i(TAG, "Activity is finishing - stopping playback");
            try {
                PlaybackService.stopNow(this);
            } catch (Exception e2) {
                Log.w(TAG, "stopNow", e2);
            }
        }
        if (sWeb != null) {
            if (!keepMusic) {
                try {
                    if (sWeb.getParent() instanceof ViewGroup) {
                        ((ViewGroup) sWeb.getParent()).removeView(sWeb);
                    }
                    sWeb.destroy();
                } catch (Exception e3) {
                    Log.w(TAG, "destroy", e3);
                }
                sWeb = null;
                sLoaded = false;
                sCmdQ.clear();
            } else {
                try {
                    if (sWeb.getParent() instanceof ViewGroup) {
                        ((ViewGroup) sWeb.getParent()).removeView(sWeb);
                    }
                } catch (Exception e4) {
                    Log.w(TAG, "detach", e4);
                }
                Log.i(TAG, "Activity destroyed - WebView kept alive, music continues");
            }
        }
        super.onDestroy();
    }

    @Override // androidx.activity.ComponentActivity, android.app.Activity
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent, true);
        try {
            Intent intent2 = new Intent(intent);
            intent2.removeExtra(PlaybackService.EXTRA_PLAY);
            setIntent(intent2);
        } catch (Exception e) {
            setIntent(intent);
        }
    }

    @Override // androidx.fragment.app.FragmentActivity, android.app.Activity
    protected void onPause() {
        super.onPause();
    }

    @Override // androidx.fragment.app.FragmentActivity, android.app.Activity
    protected void onResume() {
        super.onResume();
        sAct = this;
        if (sWeb != null) {
            try {
                sWeb.onResume();
            } catch (Exception e) {
            }
            try {
                sWeb.resumeTimers();
            } catch (Exception e2) {
            }
        }
        if (this.pendingUpdate != null) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                String[] strArr = this.pendingUpdate;
                this.pendingUpdate = null;
                downloadUpdate(strArr[0], strArr[1]);
            }
        }
    }

    @Override // androidx.activity.ComponentActivity, androidx.core.app.ComponentActivity, android.app.Activity
    protected void onSaveInstanceState(Bundle bundle) {
        super.onSaveInstanceState(bundle);
        if (sWeb == null || sWeb.getUrl() == null) {
            return;
        }
        try {
            sWeb.saveState(bundle);
        } catch (Exception e) {
            Log.w(TAG, "saveState", e);
        }
    }
}
