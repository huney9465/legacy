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
import android.os.SystemClock;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import java.io.File;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.ArrayList;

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
    private String officialFor = null;   // akey whose official album cover is showing
    private String askedCover = "";
    private String rawTitle = "";   // the full video title: it still has the singer's name, needed to find the album cover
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


    /* ===================================================================================================
       v27: NATIVE PLAYER (ExoPlayer / androidx.media3)
       The song is played HERE, inside this foreground service, not by the WebView's <audio> element.
       Why: while a game (BGMI ...) is in front the WebView renderer is starved of CPU / RAM, so its audio
       stuttered and stopped. ExoPlayer lives in the app process with the foreground service, has its own
       network + decoder threads and a big buffer, so the song keeps playing smoothly.
       The page (app.js) only sends commands through the LMNative bridge (pl*) and polls plPoll().
       Everything touching `player` runs on the MAIN thread; plPoll() only reads a cached snapshot.
       =================================================================================================== */
    /** false = swiping the app away from Recents STOPS the music (what the user asked for). true = keep playing (Spotify style). */
    public static final boolean KEEP_AFTER_SWIPE = false;
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static final ArrayList<Object[]> sPend = new ArrayList<Object[]>();
    private static volatile float sVol = 1.0f;
    private static volatile float sRate = 1.0f;
    private static final String EMPTY_SNAP = "{\"s\":1,\"pw\":0,\"p\":0,\"d\":-1,\"b\":0,\"u\":\"\",\"nx\":\"\",\"er\":\"\"";
    private ExoPlayer player;
    private android.media.audiofx.BassBoost bass;
    private android.media.audiofx.Equalizer eq;
    /* v24.2 SOUND: set by the page (bridge plFx). bass on/off, bass power 0-110 %, clear voice. */
    private static volatile boolean sFxBass = false;   // v25: OFF until the user turns it on
    private static volatile boolean sFxClear = true;
    private static volatile int sFxPct = 85;
    private static volatile boolean sFxLite = false;   // free users: slightly softer / less clear highs (page sends level 60; Premium / Admin / Owner send 70)
    private static volatile int sFxLevel = 70;   // fixed output level (about -4.4 dB): the phone at full volume still lets you hear people around you
    private android.media.audiofx.LoudnessEnhancer loud;
    private static volatile float sHead = 1.0f;
    /* v24.3: the volume setting stays 60 (untouched); the song plays as if it were 64 (+6.7 %, about +0.56 dB). */
    private static final float SOUND_TRIM = 66f / 60f;   // v25: a bit louder (together with level 70)
    /* v24.2 SONG CACHE: every song that plays is kept on the phone (LRU, 256 MB); the NEXT song is downloaded into the same cache while this one plays. */
    private static SimpleCache sCache;
    private static CacheDataSource.Factory sCacheFactory;
    private final ExecutorService preEx = Executors.newSingleThreadExecutor();
    private volatile CacheWriter preW;
    private volatile String preKey = "";
    private boolean ready = false;
    private boolean metaSent = false;
    private boolean kickPending = false;
    private String plErr = "";
    private long lastSessionPush = 0;
    private volatile long snapTs = 0;
    private volatile String snapBase = EMPTY_SNAP;
    private final ArrayList<String> evs = new ArrayList<String>();
    private final Runnable plTick = new Runnable() {
        @Override
        public void run() {
            plTickRun();
        }
    };

    /** Called from the bridge (any thread). Starts the service for a first "load"/"play"; other commands are dropped if nothing runs. */
    public static void pl(final Context ctx, final String op, final String a, final double n) {
        if (ctx == null || op == null) {
            return;
        }
        if ("fx".equals(op)) {
            try {
                String[] f = (a == null ? "" : a).split(",");
                sFxBass = f.length > 0 && "1".equals(f[0].trim());
                sFxPct = Math.max(0, Math.min(110, Integer.parseInt(f.length > 1 ? f[1].trim() : "60")));
                sFxClear = f.length > 2 && "1".equals(f[2].trim());
                sFxLite = f.length > 3 && "60".equals(f[3].trim());
            } catch (Throwable t) {
                Log.w(TAG, "fx parse", t);
            }
        } else if ("vol".equals(op)) {
            sVol = (float) Math.max(0.0, Math.min(1.0, n));
        } else if ("rate".equals(op)) {
            sRate = (float) (n > 0 ? n : 1.0);
        }
        sMain.post(new Runnable() {
            @Override
            public void run() {
                PlaybackService s = sInst;
                if (s != null && s.ready) {
                    s.handlePl(op, a, n);
                    return;
                }
                if (!"load".equals(op) && !"adopt".equals(op) && !"play".equals(op)) {
                    return;   // nothing is running, so there is nothing to pause / seek / stop
                }
                synchronized (sPend) {
                    if (sPend.size() < 64) {
                        sPend.add(new Object[]{op, a, Double.valueOf(n)});
                    }
                }
                try {
                    ContextCompat.startForegroundService(ctx, new Intent(ctx, (Class<?>) PlaybackService.class).putExtra("boot", true));
                } catch (Throwable e) {
                    Log.w(TAG, "boot of the player service failed", e);
                }
            }
        });
    }

    /** The page polls this (synchronous, cheap): the last snapshot of the player + the events since the last poll. */
    public static String poll() {
        PlaybackService s = sInst;
        if (s == null) {
            return "{\"s\":0}";
        }
        return s.pollImpl();
    }

    private String pollImpl() {
        StringBuilder sb = new StringBuilder(snapBase);
        sb.append(",\"t\":").append(Math.max(0L, SystemClock.elapsedRealtime() - snapTs));
        sb.append(",\"ev\":[");
        synchronized (evs) {
            for (int i = 0; i < evs.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append('"').append(evs.get(i)).append('"');
            }
            evs.clear();
            kickPending = false;
        }
        sb.append("]}");
        return sb.toString();
    }

    private void drainPending() {
        ArrayList<Object[]> copy;
        synchronized (sPend) {
            copy = new ArrayList<Object[]>(sPend);
            sPend.clear();
        }
        ready = true;
        for (int i = 0; i < copy.size(); i++) {
            Object[] c = copy.get(i);
            handlePl((String) c[0], (String) c[1], ((Double) c[2]).doubleValue());
        }
    }

    private void addEv(String e) {
        synchronized (evs) {
            if (evs.size() > 0 && evs.get(evs.size() - 1).equals(e)) {
                return;
            }
            if (evs.size() >= 30) {
                evs.remove(0);
            }
            evs.add(e);
        }
    }

    private void handlePl(String op, String a, double n) {
        try {
            if ("load".equals(op) || "adopt".equals(op)) {
                plLoad(a == null ? "" : a, (long) n, "adopt".equals(op));
            } else if ("play".equals(op)) {
                if (player != null) {
                    if (player.getPlaybackState() == Player.STATE_IDLE && player.getMediaItemCount() > 0) {
                        player.prepare();
                    }
                    if (player.getPlaybackState() == Player.STATE_ENDED) {
                        player.seekTo(0L);
                    }
                    player.setPlayWhenReady(true);
                }
            } else if ("pause".equals(op)) {
                if (player != null) {
                    player.setPlayWhenReady(false);
                }
            } else if ("seek".equals(op)) {
                if (player != null) {
                    player.seekTo((long) Math.max(0.0, n));
                }
            } else if ("fx".equals(op)) {
                applyFx();
            } else if ("vol".equals(op)) {
                if (player != null) {
                    player.setVolume(volMul());
                }
            } else if ("rate".equals(op)) {
                if (player != null) {
                    player.setPlaybackSpeed(sRate);
                }
            } else if ("next".equals(op)) {
                plNext(a == null ? "" : a);
            } else if ("stop".equals(op)) {
                plStop();
            }
        } catch (Throwable t) {
            Log.w(TAG, "player command " + op + " failed", t);
        }
        plSnap();
    }

    private void ensurePlayer() {
        if (player != null) {
            return;
        }
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("LegacyMusicApp")
                .setConnectTimeoutMs(12000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true);
        DataSource.Factory dsf = http;
        try {
            if (sCache == null) {
                sCache = new SimpleCache(new File(getCacheDir(), "lm-songs"), new LeastRecentlyUsedCacheEvictor(256L * 1024L * 1024L), new StandaloneDatabaseProvider(this));
            }
            sCacheFactory = new CacheDataSource.Factory().setCache(sCache).setUpstreamDataSourceFactory(http).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
            dsf = sCacheFactory;
        } catch (Throwable t) {
            Log.w(TAG, "song cache not available", t);
            sCacheFactory = null;
        }
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(30000, 90000, 500, 2000)   // a big buffer ahead = a game can take the CPU for a while and the song still plays
                .build();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                        .setAudioProcessors(new AudioProcessor[] {new LmFx()})
                        .build();
            }
        };
        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dsf))
                .setLoadControl(loadControl)
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        player.setVolume(volMul());
        player.setPlaybackSpeed(sRate);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                plOnState(state);
            }

            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                addEv(playWhenReady ? "play" : "pause");
                plSnap();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    addEv("playing");
                }
                plSnap();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                String m = error == null ? "error" : (error.getErrorCodeName() + ": " + error.getMessage());
                plErr = m == null ? "error" : m;
                try {
                    if (sCache != null && player != null && player.getCurrentMediaItem() != null) {
                        sCache.removeResource(cacheKey(player.getCurrentMediaItem().mediaId));   // never keep a song that failed to play
                    }
                } catch (Throwable ignore) {
                }
                addEv("error");
                plSnap();
            }

            @Override
            public void onMediaItemTransition(MediaItem item, int reason) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    metaSent = true;
                    addEv("advanced");   // the next song (queued by plNext) started by itself, even if the page is asleep
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            plTrim();
                            plSnap();
                        }
                    });
                }
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    addEv("seeked");
                }
            }
        });
        setupFx();
        main.removeCallbacks(plTick);
        main.postDelayed(plTick, 400);
        Log.i(TAG, "ExoPlayer created");
    }

    private void plOnState(int state) {
        if (player == null) {
            return;
        }
        if (state == Player.STATE_READY) {
            if (!metaSent) {
                metaSent = true;
                addEv("loadedmetadata");
            }
            if (player.getPlayWhenReady()) {
                addEv("playing");
            }
        } else if (state == Player.STATE_BUFFERING) {
            if (player.getPlayWhenReady() && metaSent) {
                addEv("waiting");
            }
        } else if (state == Player.STATE_ENDED) {
            addEv("ended");
        }
        plSnap();
    }

    /** Opens a song. adopt = "use it if it is already the song that plays" (the page hands over after an automatic song change). */
    private void plLoad(String url, long startMs, boolean adopt) {
        if (url.length() == 0) {
            plStop();
            return;
        }
        ensurePlayer();
        plErr = "";
        int count = player.getMediaItemCount();
        int cur = Math.max(0, player.getCurrentMediaItemIndex());
        int at = -1;
        for (int i = cur; i < count; i++) {
            if (url.equals(player.getMediaItemAt(i).mediaId)) {
                at = i;
                break;
            }
        }
        long start = startMs > 0 ? startMs : 0L;
        if (at >= 0 && at == cur && adopt) {
            return;   // already playing exactly this song
        }
        if (at > cur) {   // the song that was queued as "next" is already buffered: jump straight to it (no gap, no second download)
            player.seekTo(at, start);
            plTrim();
            addEv("loadedmetadata");
            if (player.getPlaybackState() == Player.STATE_IDLE) {
                player.prepare();
            }
            return;
        }
        MediaItem item = new MediaItem.Builder().setUri(url).setMediaId(url).setCustomCacheKey(cacheKey(url)).build();
        metaSent = false;
        player.setMediaItem(item, start);
        player.prepare();
    }

    /** Queues the next songs (urls joined by \n, at most 6) after the current one. ExoPlayer buffers them one after the other and starts each
     *  gaplessly, even when the page is asleep / throttled in the background. Items that are already queued in the same order are kept. */
    private void plNext(String joined) {
        if (player == null) {
            return;
        }
        int cur = player.getCurrentMediaItemIndex();
        int count = player.getMediaItemCount();
        if (count == 0 || cur < 0) {
            return;
        }
        ArrayList<String> want = new ArrayList<String>();
        if (joined != null && joined.length() > 0) {
            String[] parts = joined.split("\n");
            for (int i = 0; i < parts.length && want.size() < 6; i++) {
                if (parts[i].length() > 0) {
                    want.add(parts[i]);
                }
            }
        }
        String curId = player.getMediaItemAt(cur).mediaId;
        int keep = 0;
        while (keep < want.size() && cur + 1 + keep < count && want.get(keep).equals(player.getMediaItemAt(cur + 1 + keep).mediaId)) {
            keep++;
        }
        int from = cur + 1 + keep;
        if (from < count) {
            player.removeMediaItems(from, count);
        }
        for (int i = keep; i < want.size(); i++) {
            String u = want.get(i);
            if (!u.equals(curId)) {
                player.addMediaItem(new MediaItem.Builder().setUri(u).setMediaId(u).setCustomCacheKey(cacheKey(u)).build());
            }
        }
        prefetch(want.size() > 0 ? want.get(0) : "");
    }

    /** Same song = same key, whatever the login / app-version part of the url is. */
    private static String cacheKey(String url) {
        String k = url == null ? "" : url;
        k = k.replaceAll("([?&])(mt|av)=[^&]*&?", "$1");
        while (k.endsWith("&") || k.endsWith("?")) {
            k = k.substring(0, k.length() - 1);
        }
        int i = k.indexOf("/api/");
        return "lm:" + (i >= 0 ? k.substring(i) : k);
    }

    /** Downloads the NEXT song into the cache (one at a time, in the background) so it starts instantly and uses no internet when played again. */
    private void prefetch(final String url) {
        final CacheDataSource.Factory f = sCacheFactory;
        if (f == null || url == null || url.length() == 0) {
            return;
        }
        final String key = cacheKey(url);
        if (key.equals(preKey)) {
            return;
        }
        try {
            CacheWriter old = preW;
            if (old != null) {
                old.cancel();
            }
        } catch (Throwable ignore) {
        }
        preKey = key;
        preEx.execute(new Runnable() {
            @Override
            public void run() {
                if (!key.equals(preKey)) {
                    return;
                }
                try {
                    DataSpec spec = new DataSpec.Builder().setUri(url).setKey(key).build();
                    CacheWriter w = new CacheWriter(f.createDataSource(), spec, null, null);
                    preW = w;
                    w.cache();
                } catch (Throwable t) {
                    Log.w(TAG, "prefetch stopped", t);
                }
            }
        });
    }

    private void setupFx() {
        int sid = player.getAudioSessionId();
        try {
            bass = new android.media.audiofx.BassBoost(0, sid);
        } catch (Throwable t) {
            Log.w(TAG, "bass boost not available", t);
            bass = null;
        }
        try {
            eq = new android.media.audiofx.Equalizer(0, sid);
            eq.setEnabled(true);
        } catch (Throwable t) {
            Log.w(TAG, "equalizer not available", t);
            eq = null;
        }
        applyFx();
    }

    /** v24.4: bass power curve. 0-60 % is the same shape as before (x1.03); 60-110 % rises about 2.8x faster. */
    private static float fxCurve(float pct) {
        return pct <= 0.6f ? pct : 0.6f + (pct - 0.6f) * 2.8f;
    }

    /** v24.4: BassBoost strength (0-1000). 60 % -> 105 (v24.3 was 102), 110 % -> 700. */
    private static int fxStrength(int p) {
        float st = p <= 60 ? p * 1.75f : 105f + (p - 60) * 11.9f;
        return Math.max(0, Math.min(1000, Math.round(st)));
    }

    /** Deep bass stays low and in the background (60-250 Hz up, low-mud down), the voice (0.7-3 kHz) comes forward, 3-7 kHz is never pushed (not sharp). */
    /** v25.3: with the in-app sound (LmFx) the song plays at its own level (the demo level); the old fixed trim only applies to the phone-effects fallback. */
    private static final boolean DSP = true;

    private float volMul() {
        return DSP ? sVol : sVol * sHead * Math.min(1f, sFxLevel / 100f) * SOUND_TRIM;
    }

    private void applyFx() {
        if (DSP) {   // v25.3: the sound is made by LmFx (same on every phone) -> the phone's own Equalizer / BassBoost / Loudness stay flat and off
            LmFx.sOn = sFxBass;
            LmFx.sPct = sFxPct;
            LmFx.sLite = sFxLite;
            try {
                if (eq != null) {
                    short nb = eq.getNumberOfBands();
                    for (short b = 0; b < nb; b++) {
                        eq.setBandLevel(b, (short) 0);
                    }
                    eq.setEnabled(false);
                }
                if (bass != null) {
                    bass.setStrength((short) 0);
                    bass.setEnabled(false);
                }
                if (loud != null) {
                    loud.setEnabled(false);
                }
            } catch (Throwable t) {
                Log.w(TAG, "fx flat", t);
            }
            sHead = 1.0f;
            try {
                if (player != null) {
                    player.setVolume(volMul());
                }
            } catch (Throwable ignore) {
            }
            return;
        }
        float top = 0f;
        try {
            if (eq != null) {
                short n = eq.getNumberOfBands();
                short[] r = eq.getBandLevelRange();
                float pct = sFxPct / 100f;
                for (short i = 0; i < n; i++) {
                    float hz = eq.getCenterFreq(i) / 1000f;
                    float db = 0f;
                    if (sFxBass) {
                        if (hz <= 110f) {
                            db += 5.6f * fxCurve(pct);            // v24.4: +3 % over v24.3 (2.6) up to 60 %; above 60 % it climbs steeply so 110 % is a heavy, felt bass
                        }
                        float k = Math.min(1f, pct / 0.6f);
                        if (hz > 110f && hz <= 450f) {
                            db -= 1.5f * k;                         // no "beep" in the bass, only a deep dum-dum                         // clears the space between bass and voice (no mud)
                        } else if (hz >= 700f && hz < 1500f) {
                            db -= 0.7f * k;
                        } else if (hz >= 1500f && hz <= 3200f) {
                            db -= 0.2f * k;
                        } else if (hz > 4500f && hz <= 7000f) {
                            db -= 1.3f * k;                         // never sharp, relaxing
                        } else if (hz > 7000f) {
                            db -= 0.3f * k;
                        }
                    }
                    if (!sFxBass) {                                 // v25: Bass boost OFF = still a little deeper + the sharp highs tamed
                        if (hz <= 110f) {
                            db += 4.5f;
                        }
                    }
                    /* v25.1: the "tune" (lead / synth) was too loud and piercing -> 1.2-9 kHz is lowered in BOTH modes */
                    if (hz >= 1000f && hz < 1800f) {
                        db -= 1.5f;
                    } else if (hz >= 1800f && hz <= 3200f) {
                        db -= 4.0f;
                    } else if (hz > 3200f && hz <= 4500f) {
                        db -= 6.0f;
                    } else if (hz > 4500f && hz <= 7000f) {
                        db -= 5.5f;
                    } else if (hz > 7000f) {
                        db -= 3.5f;
                    }
                    if (sFxClear) {                                 // the singer comes to the front (same time as the bass, only clearer)
                        if (hz >= 700f && hz < 1500f) {
                            db += 1.25f;   // v24.3: voice a little more (about +1-2 % with the lower bass headroom)
                        } else if (hz >= 1500f && hz <= 3200f) {
                            db += 1.6f;
                        } else if (hz > 3200f && hz <= 4500f) {
                            db += 0.55f;
                        }
                    }
                    if (db > top) {
                        top = db;
                    }
                    int mb = Math.max(r[0], Math.min(r[1], Math.round(db * 100f)));
                    eq.setBandLevel(i, (short) mb);
                }
                eq.setEnabled(true);
            }
        } catch (Throwable t) {
            Log.w(TAG, "equalizer", t);
        }
        try {
            if (bass != null) {
                int st = sFxBass ? fxStrength(sFxPct) : 260;   // v25: OFF still keeps a light low end (140) so the headphones feel a little thump   // v24.4: +3 % up to 60 %, then a steep rise (110 % = strong sub-bass)
                bass.setStrength((short) st);
                bass.setEnabled(st > 0);
            }
        } catch (Throwable t) {
            Log.w(TAG, "bass boost", t);
        }
        sHead = (float) Math.pow(10.0, -Math.min(top, 9f) * 0.6 / 20.0);   // headroom so the boost never clips
        try {   // Song volume: 80-100 % = quieter (relaxing), above 100 % = a little extra gain
            if (loud == null && player != null) {
                loud = new android.media.audiofx.LoudnessEnhancer(player.getAudioSessionId());
            }
            if (loud != null) {
                loud.setTargetGain(Math.round(Math.max(0, sFxLevel - 100) * 30f));
                loud.setEnabled(sFxLevel > 100);
            }
        } catch (Throwable t) {
            Log.w(TAG, "loudness", t);
        }
        try {
            if (player != null) {
                player.setVolume(volMul());
            }
        } catch (Throwable ignore) {
        }
    }

    private void plTrim() {
        try {
            if (player == null) {
                return;
            }
            while (player.getCurrentMediaItemIndex() > 0) {
                player.removeMediaItem(0);
            }
        } catch (Throwable t) {
            Log.w(TAG, "trim", t);
        }
    }

    private void plStop() {
        if (player == null) {
            return;
        }
        try {
            player.stop();
            player.clearMediaItems();
        } catch (Throwable t) {
            Log.w(TAG, "stop", t);
        }
        metaSent = false;
    }

    private void plRelease() {
        main.removeCallbacks(plTick);
        try {
            if (bass != null) {
                bass.release();
            }
        } catch (Throwable t) {
            Log.w(TAG, "bass release", t);
        }
        bass = null;
        try {
            if (eq != null) {
                eq.release();
            }
        } catch (Throwable t) {
            Log.w(TAG, "eq release", t);
        }
        eq = null;
        try {
            if (loud != null) {
                loud.release();
            }
        } catch (Throwable t) {
            Log.w(TAG, "loud release", t);
        }
        loud = null;
        try {
            if (player != null) {
                player.release();
            }
        } catch (Throwable t) {
            Log.w(TAG, "player release", t);
        }
        player = null;
        snapBase = EMPTY_SNAP;
        synchronized (evs) {
            evs.clear();
            kickPending = false;
        }
    }

    private boolean plPlayingNow() {
        if (player == null) {
            return false;
        }
        int st = player.getPlaybackState();
        return player.getPlayWhenReady() && st != Player.STATE_ENDED && st != Player.STATE_IDLE;
    }

    /** Rebuilds the cached snapshot (main thread) and wakes the page when there are new events. */
    private void plSnap() {
        boolean wake = false;
        try {
            if (player == null) {
                snapBase = EMPTY_SNAP;
            } else {
                int st = player.getPlaybackState();
                long pos = Math.max(0L, player.getCurrentPosition());
                long dur = player.getDuration();
                if (dur < 0) {
                    dur = -1;
                }
                long buf = Math.max(0L, player.getBufferedPosition());
                MediaItem mi = player.getCurrentMediaItem();
                String u = mi == null ? "" : mi.mediaId;
                String nx = "";
                int cur = player.getCurrentMediaItemIndex();
                if (cur >= 0 && cur + 1 < player.getMediaItemCount()) {
                    nx = player.getMediaItemAt(cur + 1).mediaId;
                }
                snapBase = "{\"s\":" + st + ",\"pw\":" + (player.getPlayWhenReady() ? 1 : 0) + ",\"p\":" + pos + ",\"d\":" + dur
                        + ",\"b\":" + buf + ",\"u\":" + JSONObject.quote(u) + ",\"nx\":" + JSONObject.quote(nx)
                        + ",\"er\":" + JSONObject.quote(plErr);
                snapTs = SystemClock.elapsedRealtime();
            }
        } catch (Throwable t) {
            Log.w(TAG, "snapshot", t);
        }
        synchronized (evs) {
            if (!evs.isEmpty() && !kickPending) {
                kickPending = true;
                wake = true;
            }
        }
        if (wake) {
            MainActivity.kick();   // the page polls plPoll() at once (it also polls by itself every 250 ms / 1 s)
        }
    }

    /** Every 400 ms while playing: snapshot + the real position / state for the lock screen and the notification. */
    private void plTickRun() {
        main.removeCallbacks(plTick);
        if (player == null) {
            return;
        }
        plSnap();
        boolean now = plPlayingNow();
        long t = SystemClock.elapsedRealtime();
        try {
            this.posMs = Math.max(0L, player.getCurrentPosition());
            long d = player.getDuration();
            if (d > 0) {
                this.durMs = d;
            }
            if (now != this.playing) {
                this.playing = now;
                this.notifKey = "";
                publishSession();
                publishNotification();
                lastSessionPush = t;
            } else if (t - lastSessionPush > 4000) {
                publishSession();
                lastSessionPush = t;
            }
        } catch (Throwable e) {
            Log.w(TAG, "tick", e);
        }
        main.postDelayed(plTick, now ? 400 : 1500);
    }
    /* =============================== end of the native player =============================== */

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
        this.playing = player != null ? plPlayingNow() : z;   // v27: the native player knows better than the page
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
                this.rawTitle = jSONObject.optString("raw", "");
                DiscordPresence.rawTitle = this.rawTitle;
                String optString = jSONObject.optString("akey", "");
                if (optString.length() > 0 && !optString.equals(this.artKey)) {
                    this.artKey = optString;
                    this.artBmp = null;
                    this.artUrl = "";
                    this.artData = "";
                }
                String optString2 = jSONObject.optString("art", "");
                if (this.artKey.equals(this.officialFor) && this.artBmp != null) {
                    // the official cover is already showing: keep it
                } else if (optString2.length() <= 64 || !optString2.startsWith("data:image")) {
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
        if (player != null) {   // v27: real position / length from ExoPlayer, not from the (possibly sleeping) page
            try {
                this.posMs = Math.max(0L, player.getCurrentPosition());
                long dd = player.getDuration();
                if (dd > 0) {
                    this.durMs = dd;
                }
            } catch (Throwable ignored) {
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

    /** the official square album cover for the notification and the lock screen (same lookup as Discord) */
    private void lookOfficialCover() {
        final String t = this.title, a = this.artist, key = this.artKey, full = this.rawTitle.length() > 0 ? this.rawTitle : this.title;
        final long len = this.durMs;
        String ask = key + "\u0001" + t + "\u0001" + a + "\u0001" + (len > 0);
        if (t == null || t.length() == 0 || ask.equals(this.askedCover)) return;
        this.askedCover = ask;
        new Thread(new Runnable() {
            @Override public void run() {
                final String url = DiscordPresence.cover(full, a, len);
                final Bitmap b = url.length() == 0 ? null : square(fetch(url), 512);
                if (b == null) return;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!t.equals(title) || !key.equals(artKey)) return;   // the song changed meanwhile
                        officialFor = key;
                        artBmp = b;
                        artUrl = url;
                        metaKey = "";
                        publishSession();
                        publishNotification();
                    }
                });
            }
        }).start();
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
            lookOfficialCover();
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
            DiscordPresence.update(this, this.title, this.artist, this.artUrl, this.playing, this.durMs, this.posMs, this.artKey);   // Discord "Listening to" status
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
                    if ("pause".equals(stringExtra)) {
                        PlaybackService.this.handlePl("pause", "", 0);
                    } else if ("play".equals(stringExtra)) {
                        PlaybackService.this.handlePl("play", "", 0);
                    }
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
        if (bitmap == null) {
            return null;
        }
        try {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            if (width <= 0 || height <= 0) {
                return bitmap;
            }
            // the WHOLE picture inside a square (dark bars for wide pictures): nothing is ever cut
            Bitmap out = Bitmap.createBitmap(i, i, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(out);
            c.drawColor(0xFF0B0B10);
            float k = Math.min((float) i / width, (float) i / height);
            float w = width * k, h = height * k;
            c.drawBitmap(bitmap, null, new android.graphics.RectF((i - w) / 2, (i - h) / 2, (i + w) / 2, (i + h) / 2), new android.graphics.Paint(2));
            return out;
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
        plRelease();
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
        plRelease();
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
        preEx.shutdownNow();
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
        try { drainPending(); } catch (Throwable ignored) { }   // v27: commands that arrived before the service existed
        if (intent.getBooleanExtra("boot", false)) {
            return 1;   // started only to own the native player: nothing else to do
        }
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
        /* v27: swiping the app away from Recents STOPS the music + removes the notification (KEEP_AFTER_SWIPE = false).
           (v26 kept it playing on purpose; set KEEP_AFTER_SWIPE = true above to get that behaviour back.) */
        if (!KEEP_AFTER_SWIPE) {
            Log.i(TAG, "task removed - stopping playback");
            try {
                stopPlayback();
            } catch (Throwable e) {
                Log.w(TAG, "stop on task removed", e);
            }
            try {
                MainActivity.releaseDetachedWeb();   // no page left running in the background
            } catch (Throwable e) {
                Log.w(TAG, "release web", e);
            }
        } else {
            Log.i(TAG, "task removed - keeping playback alive");
            try {
                setWake(this.playing);
            } catch (Exception e) {
                Log.w(TAG, "wake", e);
            }
        }
        super.onTaskRemoved(intent);
    }
}
