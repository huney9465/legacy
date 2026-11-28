package com.legacymusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Base64;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlin.Metadata;
import kotlin.jvm.internal.DefaultConstructorMarker;
import kotlin.jvm.internal.Intrinsics;
import org.json.JSONObject;

/* JADX WARN: Classes with same name are omitted:
  /workspace/apk_extract/classes2.dex
 */
/* loaded from: /workspace/apk_extract/classes.dex */
public final class PlaybackService extends Service {
    public static final String ACTION_CMD = "com.legacymusic.app.CMD";
    private static final int ART_PX = 512;
    private static final String CH = "playback2";
    private static final String CH_LIVE = "live2";
    public static final String EXTRA_PLAY = "lm_play";
    private static final int FGS_TYPE = 2;
    private static final int ID = 7;
    private static final int ID_LIVE = 8;
    private static final String SERVER = "https://musicbot.legacycloud.fun";
    private static final String TAG = "LMPlayback";
    private static final long WAKE_MS = 600000;
    private static final long WAKE_RENEW_MS = 300000;
    private static volatile PlaybackService sInst;
    private BroadcastReceiver cmdRx;
    private NotificationManager nm;
    private MediaSessionCompat session;
    private PowerManager.WakeLock wake;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService artPool = Executors.newSingleThreadExecutor();
    private String title = "";
    private String artist = "";
    private boolean playing = false;
    private boolean fg = false;
    private long posMs = 0;
    private long durMs = 0;
    private float speed = 1.0f;
    private boolean liked = false;
    private boolean shuf = false;
    private String artUrl = "";
    private Bitmap artBmp = null;
    private String artKey = "";
    private String artData = "";
    private String notifKey = "";
    private String metaKey = "";
    private final Runnable wakeRenew = new Runnable() { // from class: com.legacymusic.app.PlaybackService.5
        @Override // java.lang.Runnable
        public void run() {
            if (PlaybackService.this.playing) {
                PlaybackService.this.setWake(true);
            }
        }
    };

    /* compiled from: PlaybackService.kt */
    @Metadata(d1 = {"\u0000.\n\u0002\u0018\u0002\n\u0002\u0010\u0000\n\u0002\b\u0002\n\u0002\u0010\u000e\n\u0002\b\u0002\n\u0002\u0010\b\n\u0000\n\u0002\u0010\u0002\n\u0000\n\u0002\u0018\u0002\n\u0002\b\u0003\n\u0002\u0010\u000b\n\u0000\b\u0086\u0003\u0018\u00002\u00020\u0001B\u0007\b\u0002¢\u0006\u0002\u0010\u0002J&\u0010\b\u001a\u00020\t2\u0006\u0010\n\u001a\u00020\u000b2\u0006\u0010\f\u001a\u00020\u00042\u0006\u0010\r\u001a\u00020\u00042\u0006\u0010\u000e\u001a\u00020\u000fR\u000e\u0010\u0003\u001a\u00020\u0004X\u0086T¢\u0006\u0002\n\u0000R\u000e\u0010\u0005\u001a\u00020\u0004X\u0082T¢\u0006\u0002\n\u0000R\u000e\u0010\u0006\u001a\u00020\u0007X\u0082T¢\u0006\u0002\n\u0000¨\u0006\u0010"}, d2 = {"Lcom/legacymusic/app/PlaybackService$Companion;", "", "()V", "ACTION_CMD", "", "CH", "ID", "", "update", "", "ctx", "Landroid/content/Context;", "title", "artist", "playing", "", "app_release"}, k = 1, mv = {1, 9, 0}, xi = 48)
    /* loaded from: /workspace/apk_extract/classes2.dex */
    public static final class Companion {
        private Companion() {
        }

        public /* synthetic */ Companion(DefaultConstructorMarker defaultConstructorMarker) {
            this();
        }

        public final void update(Context ctx, String title, String artist, boolean playing) {
            Intrinsics.checkNotNullParameter(ctx, "ctx");
            Intrinsics.checkNotNullParameter(title, "title");
            Intrinsics.checkNotNullParameter(artist, "artist");
            Intent putExtra = new Intent(ctx, (Class<?>) PlaybackService.class).putExtra("t", title).putExtra("a", artist).putExtra("p", playing);
            Intrinsics.checkNotNullExpressionValue(putExtra, "putExtra(...)");
            if (title.length() == 0) {
                /* v26 FIX: an empty title is a TRANSIENT state (the WebView is reloading / the page
                   is being restored). Stopping the service here killed the music on every app
                   restart. Nothing to show -> simply keep the current notification. */
                return;
            }
            try {
                ContextCompat.startForegroundService(ctx, putExtra);
            } catch (Exception unused) {
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void applyState(String str, String str2, boolean z, String str3) {
        if (str == null) {
            str = "";
        }
        this.title = str;
        if (str2 == null) {
            str2 = "";
        }
        this.artist = str2;
        this.playing = z;
        if (str3 != null && str3.length() > 1) {
            try {
                JSONObject jSONObject = new JSONObject(str3);
                this.posMs = Math.max(0L, jSONObject.optLong("pos", this.posMs));
                this.durMs = Math.max(0L, jSONObject.optLong("dur", this.durMs));
                this.liked = jSONObject.optBoolean("liked", this.liked);
                this.shuf = jSONObject.optBoolean("shuf", this.shuf);
                double optDouble = jSONObject.optDouble("speed", this.speed);
                if (optDouble <= 0.0d) {
                    optDouble = 1.0d;
                }
                this.speed = (float) optDouble;
                String optString = jSONObject.optString("akey", "");
                if (optString.length() > 0 && !optString.equals(this.artKey)) {
                    this.artKey = optString;
                    this.artBmp = null;
                    this.artUrl = "";
                    this.artData = "";
                }
                String optString2 = jSONObject.optString("art", "");
                if (optString2.length() <= 64 || !optString2.startsWith("data:image")) {
                    if (this.artBmp == null) {
                        String optString3 = jSONObject.optString("thumb", "");
                        if (optString3.length() == 0) {
                            optString3 = jSONObject.optString("thumb2", "");
                        }
                        if (optString3.length() > 0 && !optString3.equals(this.artUrl)) {
                            loadArt(optString3);
                        } else if (optString3.length() == 0 && this.artUrl.length() > 0) {
                            this.artUrl = "";
                            this.artBmp = null;
                        }
                    }
                } else if (!optString2.equals(this.artData)) {
                    this.artData = optString2;
                    setArtFromData(optString2);
                }
            } catch (Exception e) {
                Log.w(TAG, "bad nowPlaying json", e);
            }
        }
        publishSession();
        String str4 = this.title + "\u0001" + this.artist + "\u0001" + (this.playing ? 1 : 0) + "\u0001" + (this.liked ? 1 : 0) + "\u0001" + (this.shuf ? 1 : 0) + "\u0001" + (this.artBmp != null ? this.artUrl : "");
        if (str4.equals(this.notifKey)) {
            return;
        }
        this.notifKey = str4;
        publishNotification();
    }

    private Notification buildLiveNotification() {
        Notification buildLivePlatform;
        String str = this.title.length() == 0 ? "Legacy Music" : this.title;
        String str2 = this.artist.length() == 0 ? str : str + " • " + this.artist;
        if (Build.VERSION.SDK_INT >= 36 && (buildLivePlatform = buildLivePlatform(str, str2)) != null) {
            return buildLivePlatform;
        }
        NotificationCompat.Builder style = new NotificationCompat.Builder(this, CH_LIVE).setSmallIcon(R.drawable.ic_stat_music).setContentTitle(str).setContentText(str2).setContentIntent(contentIntent()).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false).setVisibility(1).setPriority(-1).setGroup("lm_media").setStyle(new NotificationCompat.BigTextStyle().bigText(str2));
        if (this.artBmp != null) {
            style.setLargeIcon(this.artBmp);
        }
        promoteOngoing(style, chipText(str));
        return style.build();
    }

    private Notification buildLivePlatform(String str, String str2) {
        boolean z;
        try {
            Notification.Builder style = new Notification.Builder(this, CH_LIVE).setSmallIcon(R.drawable.ic_stat_music).setContentTitle(str).setContentText(str2).setContentIntent(contentIntent()).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setVisibility(1).setGroup("lm_media").setStyle(new Notification.BigTextStyle().bigText(str2));
            if (this.artBmp != null) {
                style.setLargeIcon(this.artBmp);
            }
            Class<?> cls = style.getClass();
            try {
                cls.getMethod("setRequestPromotedOngoing", Boolean.TYPE).invoke(style, Boolean.TRUE);
                z = true;
            } catch (Throwable th) {
                Log.w(TAG, "setRequestPromotedOngoing missing", th);
                z = false;
            }
            try {
                cls.getMethod("setShortCriticalText", String.class).invoke(style, chipText(str));
            } catch (Throwable th2) {
                Log.w(TAG, "setShortCriticalText missing", th2);
            }
            Notification build = style.build();
            try {
                Log.i(TAG, "Live Update: requested=" + z + " promotable=" + ((Boolean) Notification.class.getMethod("hasPromotableCharacteristics", new Class[0]).invoke(build, new Object[0])).booleanValue() + " allowedInSettings=" + ((Boolean) NotificationManager.class.getMethod("canPostPromotedNotifications", new Class[0]).invoke(this.nm, new Object[0])).booleanValue());
            } catch (Throwable th3) {
            }
            return build;
        } catch (Throwable th4) {
            Log.w(TAG, "buildLivePlatform failed - using compat builder", th4);
            return null;
        }
    }

    private Notification buildNotification() {
        String str = this.title.length() == 0 ? "Legacy Music" : this.title;
        NotificationCompat.Builder addAction = new NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_stat_music).setContentTitle(str).setContentText(this.artist).setContentIntent(contentIntent()).setDeleteIntent(cmd("pause", 9)).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setVisibility(1).setCategory(NotificationCompat.CATEGORY_TRANSPORT).setPriority(-1).setGroup("lm_media").addAction(android.R.drawable.ic_media_previous, "Previous", cmd("prev", 1)).addAction(this.playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, this.playing ? "Pause" : "Play", cmd("toggle", 2)).addAction(android.R.drawable.ic_media_next, "Next", cmd("next", 3));
        if (this.artBmp != null) {
            addAction.setLargeIcon(this.artBmp);
        }
        if (this.session != null) {
            addAction.setStyle(new androidx.media.app.NotificationCompat.MediaStyle().setMediaSession(this.session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        }
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                addAction.setForegroundServiceBehavior(1);
            } catch (Throwable th) {
            }
        }
        promoteOngoing(addAction, str);
        return addAction.build();
    }

    private void buildSession() {
        try {
            this.session = new MediaSessionCompat(this, "LegacyMusic");
            this.session.setFlags(3);
            this.session.setCallback(new MediaSessionCompat.Callback() { // from class: com.legacymusic.app.PlaybackService.3
                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onPause() {
                    PlaybackService.sendCmd(PlaybackService.this, "pause");
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onPlay() {
                    PlaybackService.sendCmd(PlaybackService.this, "play");
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onSeekTo(long j) {
                    PlaybackService.sendCmd(PlaybackService.this, "seek:" + j);
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onSetShuffleMode(int i) {
                    PlaybackService.sendCmd(PlaybackService.this, "shuffle");
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onSkipToNext() {
                    PlaybackService.sendCmd(PlaybackService.this, "next");
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onSkipToPrevious() {
                    PlaybackService.sendCmd(PlaybackService.this, "prev");
                }

                @Override // android.support.v4.media.session.MediaSessionCompat.Callback
                public void onStop() {
                    PlaybackService.sendCmd(PlaybackService.this, "pause");
                }
            });
            this.session.setSessionActivity(contentIntent());
            this.session.setMediaButtonReceiver(mediaButtonIntent());
            this.session.setActive(true);
        } catch (Exception e) {
            Log.e(TAG, "MediaSession could not be created", e);
        }
    }

    private void cancelLive() {
        try {
            if (this.nm != null) {
                this.nm.cancel(8);
            }
        } catch (Throwable th) {
        }
    }

    private static String chipText(String str) {
        if (str == null) {
            return "";
        }
        String trim = str.trim();
        return trim.length() > 8 ? trim.substring(0, 7) + "…" : trim;
    }

    private PendingIntent cmd(String str, int i) {
        return PendingIntent.getBroadcast(this, i, new Intent(ACTION_CMD).setPackage(getPackageName()).putExtra("cmd", str), Build.VERSION.SDK_INT >= 23 ? 201326592 : 134217728);
    }

    private PendingIntent contentIntent() {
        return PendingIntent.getActivity(this, 0, new Intent(this, (Class<?>) MainActivity.class).addFlags(536870912).putExtra(EXTRA_PLAY, true), Build.VERSION.SDK_INT >= 23 ? 201326592 : 134217728);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26 || this.nm == null) {
            return;
        }
        try {
            if (this.nm.getNotificationChannel(CH) == null) {
                NotificationChannel notificationChannel = new NotificationChannel(CH, "Now playing", 2);
                notificationChannel.setSound(null, null);
                notificationChannel.enableVibration(false);
                notificationChannel.enableLights(false);
                notificationChannel.setLockscreenVisibility(1);
                notificationChannel.setShowBadge(false);
                this.nm.createNotificationChannel(notificationChannel);
                try {
                    this.nm.deleteNotificationChannel("playback");
                } catch (Exception e) {
                }
            }
            if (this.nm.getNotificationChannel(CH_LIVE) == null) {
                NotificationChannel notificationChannel2 = new NotificationChannel(CH_LIVE, "Now playing (status chip)", 2);
                notificationChannel2.setSound(null, null);
                notificationChannel2.enableVibration(false);
                notificationChannel2.enableLights(false);
                notificationChannel2.setLockscreenVisibility(1);
                notificationChannel2.setShowBadge(false);
                this.nm.createNotificationChannel(notificationChannel2);
            }
        } catch (Exception e2) {
            Log.w(TAG, "createChannel failed", e2);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void ensureForeground() {
        if (this.fg) {
            return;
        }
        try {
            Notification buildNotification = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                ServiceCompat.startForeground(this, 7, buildNotification, 2);
            } else {
                startForeground(7, buildNotification);
            }
            this.fg = true;
        } catch (Throwable e) {
            Log.w(TAG, "ensureForeground failed", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Removed duplicated region for block: B:81:0x0160 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:87:? A[SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:88:0x015b A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX WARN: Type inference failed for: r0v19, types: [java.net.HttpURLConnection] */
    /* JADX WARN: Type inference failed for: r0v20 */
    /* JADX WARN: Type inference failed for: r0v21 */
    /* JADX WARN: Type inference failed for: r0v23 */
    /* JADX WARN: Type inference failed for: r0v24, types: [android.graphics.Bitmap] */
    /* JADX WARN: Type inference failed for: r0v26 */
    /* JADX WARN: Type inference failed for: r0v28 */
    /* JADX WARN: Type inference failed for: r0v8, types: [android.graphics.Bitmap] */
    /* JADX WARN: Type inference failed for: r3v1 */
    /* JADX WARN: Type inference failed for: r3v10 */
    /* JADX WARN: Type inference failed for: r3v2 */
    /* JADX WARN: Type inference failed for: r3v3, types: [java.io.InputStream] */
    /* JADX WARN: Type inference failed for: r3v4, types: [java.io.InputStream] */
    /* JADX WARN: Type inference failed for: r3v5 */
    /* JADX WARN: Type inference failed for: r3v6 */
    /* JADX WARN: Type inference failed for: r3v8 */
    /* JADX WARN: Type inference failed for: r3v9 */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct add '--show-bad-code' argument
    */
    public android.graphics.Bitmap fetch(java.lang.String url) {
        /* FIX: JADX could not decompile this method and left `throw new UnsupportedOperationException`.
           It runs on the artPool thread for EVERY new song (cover fallback), and an uncaught exception
           on that thread killed the whole app = "the app throws me out when I play a song".
           Rewritten by hand; it can never throw (returns null on any problem). */
        java.net.HttpURLConnection conn = null;
        java.io.InputStream in = null;
        try {
            if (url == null || url.length() == 0 || url.startsWith("data:")) return null;
            if (url.startsWith("//")) url = "https:" + url;
            else if (url.startsWith("/")) url = SERVER + url;
            if (!url.startsWith("http")) return null;
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "LegacyMusicApp");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            in = conn.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 3000000) return null;      // sanity cap (3 MB)
                bos.write(buf, 0, n);
            }
            byte[] data = bos.toByteArray();
            if (data.length < 200) return null;
            BitmapFactory.Options o1 = new BitmapFactory.Options();
            o1.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o1);
            int sample = 1;
            while (Math.max(o1.outWidth, o1.outHeight) / sample > 1024) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Throwable t) {
            Log.w(TAG, "cover fetch failed", t);
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) { }
        }
    }

    public static boolean isPlaying() {
        PlaybackService playbackService = sInst;
        return playbackService != null && playbackService.playing;
    }

    public static boolean isRunning() {
        return sInst != null;
    }

    private void loadArt(final String str) {
        this.artUrl = str;
        final String str2 = this.artKey;
        this.artPool.execute(new Runnable() { // from class: com.legacymusic.app.PlaybackService.4
            @Override // java.lang.Runnable
            public void run() {
                try {
                    Bitmap square;
                    Bitmap fetch = PlaybackService.this.fetch(str);
                    if (fetch != null && str.equals(PlaybackService.this.artUrl) && str2.equals(PlaybackService.this.artKey) && (square = PlaybackService.square(fetch, 512)) != null) {
                        PlaybackService.this.artBmp = square;
                        PlaybackService.this.main.post(new Runnable() { // from class: com.legacymusic.app.PlaybackService.4.1
                            @Override // java.lang.Runnable
                            public void run() {
                                PlaybackService.this.publishSession();
                                PlaybackService.this.publishNotification();
                            }
                        });
                    }
                } catch (Throwable th) {
                    Log.w(TAG, "loadArt failed", th);   // never let a cover problem kill the app
                }
            }
        });
    }

    private PendingIntent mediaButtonIntent() {
        Intent intent = new Intent("android.intent.action.MEDIA_BUTTON").setPackage(getPackageName());
        intent.setClass(this, MediaButtonRx.class);
        int i = 134217728;
        if (Build.VERSION.SDK_INT >= 31) {
            i = 167772160;
        } else if (Build.VERSION.SDK_INT >= 23) {
            i = 201326592;
        }
        return PendingIntent.getBroadcast(this, 0, intent, i);
    }

    /* v26 FIX: the decompiler emitted Kotlin's "?? r1 = 0;" here, which is NOT valid Java and
       broke the build ("illegal start of expression"). Rewritten as a plain Java reflection walk
       that unwraps NotificationCompat.Builder -> ... -> android.app.Notification.Builder and then
       calls the Android 16 Live Update methods on it. Everything is Object-typed, so no bogus casts. */
    private void promoteOngoing(NotificationCompat.Builder builder, String str) {
        if (Build.VERSION.SDK_INT < 36) {
            return;
        }
        Object target = builder;
        for (int i = 0; i < 4 && target != null; i++) {
            Object next = null;
            try {
                Class<?> cls = target.getClass();
                while (cls != null) {
                    try {
                        Field f = cls.getDeclaredField("mBuilder");
                        f.setAccessible(true);
                        next = f.get(target);
                        break;
                    } catch (NoSuchFieldException e) {
                        cls = cls.getSuperclass();
                    }
                }
            } catch (Throwable th) {
                Log.w(TAG, "Live Update not available", th);
                return;
            }
            if (next == null) {
                break;
            }
            target = next;
            if ("android.app.Notification$Builder".equals(target.getClass().getName())) {
                break;
            }
        }
        if (target == null) {
            return;
        }
        Class<?> cls2 = target.getClass();
        try {
            cls2.getMethod("setRequestPromotedOngoing", Boolean.TYPE).invoke(target, Boolean.TRUE);
            Log.i(TAG, "Live Update requested");
        } catch (Throwable th2) {
            Log.w(TAG, "Live Update flag not supported", th2);
        }
        if (str != null && str.length() > 0) {
            try {
                cls2.getMethod("setShortCriticalText", String.class).invoke(target, str);
            } catch (Throwable th3) {
                Log.w(TAG, "Live Update text not supported", th3);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void publishNotification() {
        if (this.nm == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") == 0) {
                this.nm.notify(7, buildNotification());
                try {
                    if (this.playing) {
                        this.nm.notify(8, buildLiveNotification());
                    } else {
                        this.nm.cancel(8);
                    }
                } catch (Throwable th) {
                    Log.w(TAG, "live update notification failed", th);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "notify failed", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void publishSession() {
        MediaSessionCompat mediaSessionCompat = this.session;
        if (mediaSessionCompat == null) {
            return;
        }
        try {
            String str = this.title + "\u0001" + this.artist + "\u0001" + this.durMs + "\u0001" + (this.artBmp != null ? this.artUrl : "");
            if (!str.equals(this.metaKey)) {
                this.metaKey = str;
                MediaMetadataCompat.Builder putLong = new MediaMetadataCompat.Builder().putString(MediaMetadataCompat.METADATA_KEY_TITLE, this.title).putString(MediaMetadataCompat.METADATA_KEY_ARTIST, this.artist).putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Legacy Music").putLong(MediaMetadataCompat.METADATA_KEY_DURATION, this.durMs);
                if (this.artBmp != null) {
                    putLong.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, this.artBmp);
                    putLong.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, this.artBmp);
                }
                mediaSessionCompat.setMetadata(putLong.build());
            }
            mediaSessionCompat.setPlaybackState(new PlaybackStateCompat.Builder().setActions(823L).setState(this.playing ? 3 : 2, this.posMs, this.speed).build());
        } catch (Exception e) {
            Log.w(TAG, "publishSession failed", e);
        }
    }

    private void registerCmdReceiver() {
        try {
            this.cmdRx = new BroadcastReceiver() { // from class: com.legacymusic.app.PlaybackService.6
                @Override // android.content.BroadcastReceiver
                public void onReceive(Context context, Intent intent) {
                    String stringExtra;
                    if (intent == null || (stringExtra = intent.getStringExtra("cmd")) == null || stringExtra.length() == 0) {
                        return;
                    }
                    MainActivity.deliverCmd(stringExtra);
                }
            };
            IntentFilter intentFilter = new IntentFilter(ACTION_CMD);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(this.cmdRx, intentFilter, 4);
            } else {
                ContextCompat.registerReceiver(this, this.cmdRx, intentFilter, 4);
            }
        } catch (Exception e) {
            Log.w(TAG, "cmd receiver failed", e);
        }
    }

    static void sendCmd(Context context, String str) {
        try {
            context.sendBroadcast(new Intent(ACTION_CMD).setPackage(context.getPackageName()).putExtra("cmd", str));
        } catch (Exception e) {
            Log.w(TAG, "sendCmd failed", e);
        }
    }

    private void setArtFromData(String str) {
        byte[] decode;
        Bitmap square;
        int i = 1;
        try {
            int indexOf = str.indexOf(44);
            if (indexOf < 0 || indexOf + 1 >= str.length() || (decode = Base64.decode(str.substring(indexOf + 1), 0)) == null || decode.length < 200) {
                return;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(decode, 0, decode.length, options);
            while (Math.max(options.outWidth, options.outHeight) / i > 512) {
                i *= 2;
            }
            BitmapFactory.Options options2 = new BitmapFactory.Options();
            options2.inSampleSize = i;
            Bitmap decodeByteArray = BitmapFactory.decodeByteArray(decode, 0, decode.length, options2);
            if (decodeByteArray == null || (square = square(decodeByteArray, 512)) == null) {
                return;
            }
            this.artUrl = "data:" + str.length();
            this.artBmp = square;
        } catch (Exception e) {
            Log.w(TAG, "artwork (data url) failed", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void setWake(boolean z) {
        try {
            if (!z) {
                this.main.removeCallbacks(this.wakeRenew);
                if (this.wake == null || !this.wake.isHeld()) {
                    return;
                }
                this.wake.release();
                return;
            }
            if (this.wake == null) {
                PowerManager powerManager = (PowerManager) getSystemService("power");
                if (powerManager == null) {
                    return;
                }
                this.wake = powerManager.newWakeLock(1, "legacymusic:play");
                this.wake.setReferenceCounted(false);
            }
            this.wake.acquire(WAKE_MS);
            this.main.removeCallbacks(this.wakeRenew);
            this.main.postDelayed(this.wakeRenew, WAKE_RENEW_MS);
        } catch (Exception e) {
            Log.w(TAG, "wake lock failed", e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static Bitmap square(Bitmap bitmap, int i) {
        Bitmap createScaledBitmap;
        if (bitmap == null) {
            return null;
        }
        try {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            if (width <= 0 || height <= 0) {
                return bitmap;
            }
            int min = Math.min(width, height);
            Bitmap createBitmap = (min == width && min == height) ? bitmap : Bitmap.createBitmap(bitmap, (width - min) / 2, (height - min) / 2, min, min);
            if (createBitmap == null) {
                return bitmap;
            }
            if (min != i && (createScaledBitmap = Bitmap.createScaledBitmap(createBitmap, i, i, true)) != null) {
                if (createScaledBitmap != createBitmap && createBitmap != bitmap) {
                    createBitmap.recycle();
                }
                if (createScaledBitmap != bitmap && bitmap != createBitmap) {
                    bitmap.recycle();
                }
                return createScaledBitmap;
            }
            return createBitmap;
        } catch (Throwable th) {
            Log.w(TAG, "cover crop failed", th);
            return bitmap;
        }
    }

    public static void stopNow(Context context) {
        PlaybackService playbackService = sInst;
        if (playbackService != null) {
            playbackService.main.post(new Runnable() { // from class: com.legacymusic.app.PlaybackService.2
                @Override // java.lang.Runnable
                public void run() {
                    PlaybackService playbackService2 = PlaybackService.sInst;
                    if (playbackService2 != null) {
                        playbackService2.stopPlayback();
                    }
                }
            });
        }
        if (context != null) {
            try {
                context.stopService(new Intent(context, (Class<?>) PlaybackService.class));
            } catch (Exception e) {
                Log.w(TAG, "stopService failed", e);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void stopPlayback() {
        this.playing = false;
        cancelLive();
        try {
            sendCmd(this, "pause");
        } catch (Exception e) {
            Log.w(TAG, "pause cmd", e);
        }
        try {
            if (this.session != null) {
                this.session.setActive(false);
            }
        } catch (Exception e2) {
            Log.w(TAG, "session off", e2);
        }
        try {
            setWake(false);
        } catch (Exception e3) {
            Log.w(TAG, "wake off", e3);
        }
        try {
            ServiceCompat.stopForeground(this, 1);
        } catch (Exception e4) {
            try {
                stopForeground(true);
            } catch (Exception e5) {
                Log.w(TAG, "stopForeground", e5);
            }
        }
        this.fg = false;
        stopSelf();
    }

    public static void update(Context context, String str, String str2, boolean z, String str3) {
        if (context == null) {
            return;
        }
        /* v26 FIX: parameters are no longer final (javac: "final parameter may not be assigned"),
           and the values the anonymous Runnable needs are copied into final locals. */
        final String title = str == null ? "" : str;
        final String artist = str2 == null ? "" : str2;
        final String extra = str3 == null ? "" : str3;
        final boolean playing = z;
        str = title;
        str2 = artist;
        str3 = extra;
        /* v26 FIX (BUG 5): an empty title means the WebView is reloading / the page is tearing
           down. That must NEVER stop the music - it used to call stopPlayback() here, so every
           website restart killed playback. Real stops come through the "pause" command. */
        if (title.length() == 0) {
            Log.i(TAG, "update() with empty title - keeping current playback");
            return;
        }
        PlaybackService playbackService = sInst;
        if (playbackService != null) {
            playbackService.main.post(new Runnable() { // from class: com.legacymusic.app.PlaybackService.1
                @Override // java.lang.Runnable
                public void run() {
                    PlaybackService playbackService2 = PlaybackService.sInst;
                    if (playbackService2 == null) {
                        return;
                    }
                    playbackService2.applyState(title, artist, playing, extra);
                    playbackService2.ensureForeground();
                }
            });
        } else if (str.length() != 0) {
            try {
                String small = extra.length() > 200000 ? "" : extra;   // a huge base64 cover must not travel in an Intent
                ContextCompat.startForegroundService(context, new Intent(context, (Class<?>) PlaybackService.class).putExtra("t", str).putExtra("a", str2).putExtra("p", z).putExtra("j", small));
            } catch (Throwable e) {
                Log.w(TAG, "startForegroundService failed", e);
            }
        }
    }

    @Override // android.app.Service
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override // android.app.Service
    public void onCreate() {
        super.onCreate();
        sInst = this;
        this.nm = (NotificationManager) getSystemService("notification");
        createChannel();
        buildSession();
        registerCmdReceiver();
        Log.i(TAG, "service created");
    }

    @Override // android.app.Service
    public void onDestroy() {
        Log.i(TAG, "service destroyed");
        cancelLive();
        try {
            setWake(false);
        } catch (Exception e) {
            Log.w(TAG, "wake release", e);
        }
        try {
            if (this.cmdRx != null) {
                unregisterReceiver(this.cmdRx);
            }
        } catch (Exception e2) {
            Log.w(TAG, "unregister", e2);
        }
        this.cmdRx = null;
        try {
            if (this.session != null) {
                this.session.setActive(false);
                this.session.release();
            }
        } catch (Exception e3) {
            Log.w(TAG, "session release", e3);
        }
        this.session = null;
        this.artPool.shutdownNow();
        sInst = null;
        super.onDestroy();
    }

    @Override // android.app.Service
    public int onStartCommand(Intent intent, int i, int i2) {
        try {
        } catch (Exception e) {
            Log.e(TAG, "onStartCommand failed", e);
        }
        if (intent == null) {
            stopSelf();
            return 2;
        }
        /* FIX: startForegroundService() obliges us to call startForeground() within ~5 s, otherwise Android kills
           the WHOLE app with "did not then call Service.startForeground()". Do it first, before anything that can
           return early or throw (ensureForeground never throws). */
        try { ensureForeground(); } catch (Throwable ignored) { }
        String stringExtra = intent.getStringExtra("t");
        String stringExtra2 = intent.getStringExtra("a");
        boolean booleanExtra = intent.getBooleanExtra("p", false);
        String stringExtra3 = intent.getStringExtra("j");
        if (stringExtra == null) {
            stringExtra = "";
        }
        if (stringExtra2 == null) {
            stringExtra2 = "";
        }
        if (stringExtra.length() == 0) {
            /* v26 FIX: never kill a song that is playing just because one update arrived without a
               title (WebView reload / page restore). Only stop when nothing is playing. */
            if (!this.playing || this.title.length() == 0) {
                stopPlayback();
                return 2;
            }
            stringExtra = this.title;
            stringExtra2 = this.artist;
        }
        try {
            applyState(stringExtra, stringExtra2, booleanExtra, stringExtra3);
            Notification buildNotification = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                ServiceCompat.startForeground(this, 7, buildNotification, 2);
            } else {
                startForeground(7, buildNotification);
            }
            this.fg = true;
        } catch (Throwable e2) {
            Log.w(TAG, "startForeground failed", e2);
        }
        setWake(booleanExtra);
        return 1;
    }

    @Override // android.app.Service
    public void onTaskRemoved(Intent intent) {
        /* v26 FIX: swiping the app from Recents used to call stopPlayback() -> it sent a "pause"
           command to the page, so the music stopped. The user wants the song to continue, so the
           foreground service, the MediaSession and the wakelock are kept alive here. */
        Log.i(TAG, "task removed - keeping playback alive");
        try {
            setWake(this.playing);
        } catch (Exception e) {
            Log.w(TAG, "wake", e);
        }
        super.onTaskRemoved(intent);
    }
}
