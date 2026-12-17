package com.legacymusic.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/** Discord Rich Presence ("Listening to <song> - <artist>" on the user's Discord profile) through the Discord Social SDK.
 *  Everything is wrapped in try/catch: if the SDK libs are not in the APK the music app works exactly as before. */
public final class DiscordPresence {
    private static final String TAG = "LMPresence";
    /** false = users never see any message. Set to true ONLY in a test build for yourself (small "Discord: ..." messages show where it stops). */
    private static final boolean DEBUG = false;
    public static final long APP_ID = 1522619721659318353L;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static boolean ok = false, inited = false, ready = false, authRunning = false, ticking = false;
    private static long lastAuthTry = 0;
    private static boolean refreshTried = false;
    private static Context app;
    private static Activity act;
    private static String access = "", refresh = "";
    private static String pTitle = "", pArtist = "", pImage = "", pKey = "";
    private static final String SITE = "https://musicbot.legacycloud.fun";
    /** Website page of the song: it opens the app when it is installed, otherwise it goes to SITE + "/install" (the page remembers the song for after the login). */
    private static final String LISTEN = SITE + "/listen";
    private static boolean pPlaying = false;
    private static long pDur = 0, pPos = 0, pStamp = 0;
    private static String sentKey = "";
    /** last real cover seen for the current song (kept so a pause/play can never turn it into the app logo) */
    private static String goodSong = "", goodImg = "";
    private static long lastSendAt = 0, lastStart = 0, songSeenAt = 0;
    private static String seenSong = "";
    private static boolean pendingPush = false;
    private static final long MIN_GAP_MS = 1200;   // Discord drops / delays updates that come too fast
    private static final Runnable PUSH_LATER = new Runnable() { @Override public void run() { pendingPush = false; push(); } };

    private static native void nInit(long appId);
    private static native void nTick();
    private static native void nAuthorize();
    private static native void nRefresh(String refresh);
    private static native void nConnect(String token);
    private static native void nSetActivity(String title, String artist, String image, long startMs, long endMs, String songUrl, String mainUrl);
    private static native void nClear();

    private DiscordPresence() {}
    static volatile String rawTitle = "";   // full video title of the playing song

    private static void toast(final String msg) {
        if (!DEBUG || app == null) return;
        H.post(new Runnable() { @Override public void run() {
            try { Toast.makeText(app, "Discord: " + msg, Toast.LENGTH_LONG).show(); } catch (Throwable ignore) {}
        } });
    }

    private static SharedPreferences sp() { return app.getSharedPreferences("lm_discord", Context.MODE_PRIVATE); }

    /** Called from MainActivity.onCreate - the Activity is needed to open the Discord login page. */
    public static synchronized void attach(Activity a) {
        act = a;
        init(a.getApplicationContext());
        try {
            Class<?> c = Class.forName("com.discord.socialsdk.DiscordSocialSdkInit");
            c.getMethod("setEngineActivity", Activity.class).invoke(null, a);
        } catch (Throwable t) { Log.w(TAG, "setEngineActivity: " + t); }
        if (ok && access.isEmpty()) { lastAuthTry = 0; maybeAuthorize(); } else if (ok) { if (!ready) reconnect(); push(); }   // ask for the Discord login as soon as the app is open
    }

    public static synchronized void detach(Activity a) { if (act == a) act = null; }

    private static void init(Context ctx) {
        if (inited) return;
        inited = true;
        app = ctx;
        try {
            Class<?> c = Class.forName("com.discord.socialsdk.DiscordSocialSdkInit");   // static init loads libdiscord_partner_sdk.so
            try { c.getMethod("initialize", Context.class).invoke(null, ctx); } catch (NoSuchMethodException nm) { /* older SDK */ }
            if (act != null) c.getMethod("setEngineActivity", Activity.class).invoke(null, act);   // MUST come before the client is created / connected
            System.loadLibrary("lmpresence");
            nInit(APP_ID);
            ok = true;
            access = sp().getString("access", "");
            refresh = sp().getString("refresh", "");
            // Discord access tokens expire (about 7 days): refresh an old one BEFORE connecting
            long exp = sp().getLong("exp", 0);
            if (!access.isEmpty()) {
                if (!refresh.isEmpty() && System.currentTimeMillis() > exp - 86_400_000L) { refreshTried = true; toast("refreshing login"); nRefresh(refresh); }
                else nConnect(access);
            }
            if (!ticking) { ticking = true; H.post(TICK); }
            Log.i(TAG, "Discord presence ready (token saved: " + !access.isEmpty() + ")");
            toast(access.isEmpty() ? "SDK loaded - login needed" : "SDK loaded - connecting");
        } catch (Throwable t) {
            ok = false;
            Log.w(TAG, "Discord presence is not available in this build: " + t);
            toast("NOT in this APK (" + t.getClass().getSimpleName() + ") - check the build log");
        }
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            try { if (ok) nTick(); } catch (Throwable ignore) {}
            H.postDelayed(this, 120);
        }
    };

    /** Called by PlaybackService every time the notification / media session is published. */
    public static void update(Context ctx, String title, String artist, String image, boolean playing, long durMs, long posMs, String key) {
        pKey = key == null ? "" : key;
        update(ctx, title, artist, image, playing, durMs, posMs);
    }

    public static void update(Context ctx, String title, String artist, String image, boolean playing, long durMs, long posMs) {
        try {
            if (!inited) { app = ctx.getApplicationContext(); if (act == null) { storeState(title, artist, image, playing, durMs, posMs); return; } init(app); }
            if (!ok) return;
            pTitle = title == null ? "" : title; pArtist = artist == null ? "" : artist; pImage = image == null ? "" : image;
            pPlaying = playing; pDur = durMs; pPos = posMs; pStamp = System.currentTimeMillis();
            if (access.isEmpty()) { maybeAuthorize(); return; }
            push();
        } catch (Throwable t) { Log.w(TAG, "update: " + t); }
    }

    private static void storeState(String title, String artist, String image, boolean playing, long durMs, long posMs) {
        pTitle = title == null ? "" : title; pArtist = artist == null ? "" : artist; pImage = image == null ? "" : image;
        pPlaying = playing; pDur = durMs; pPos = posMs; pStamp = System.currentTimeMillis();
    }

    private static void maybeAuthorize() {
        long now = System.currentTimeMillis();
        if (act == null || now - lastAuthTry < 120_000) return;   // authRunning is reset by the 2-min gate so a closed login page cannot block forever   // not more than once per 2 minutes
        authRunning = true; lastAuthTry = now;
        toast("opening login page...");
        H.post(new Runnable() { @Override public void run() { try { nAuthorize(); } catch (Throwable t) { authRunning = false; toast("login failed to start: " + t); } } });
    }

    private static long lastReconnect = 0;
    /** the connection to Discord dropped (network change, Discord restart, sleep): connect again with the saved token (max once per 15 s) */
    private static void reconnect() {
        try {
            if (!ok || access.isEmpty()) return;
            long now = System.currentTimeMillis();
            if (now - lastReconnect < 15_000) return;
            lastReconnect = now;
            nConnect(access);
        } catch (Throwable t) { Log.w(TAG, "reconnect: " + t); }
    }

    private static String cut(String s, int n) { return s == null ? "" : (s.length() > n ? s.substring(0, n) : s); }

    /** the 11-character YouTube id of the playing song, taken from the key "uri|id|thumbnail" that the web app sends (empty if unknown) */
    private static String videoId() {
        try {
            String[] p = pKey.split("\\|", -1);
            if (p.length > 1 && p[1].matches("^[A-Za-z0-9_-]{11}$")) return p[1];
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:youtube\\.com/(?:watch\\?[^#]*v=|shorts/)|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(p.length > 0 ? p[0] : "");
            if (m.find()) return m.group(1);
        } catch (Throwable ignore) {}
        return "";
    }

    /** turns a thumbnail string into an absolute http(s) url, or "" (data: urls, blanks and junk cannot be shown by Discord) */
    private static String absUrl(String u) {
        if (u == null) return "";
        u = u.trim();
        if (u.startsWith("//")) u = "https:" + u;
        else if (u.startsWith("/")) u = SITE + u;
        if (!(u.startsWith("http://") || u.startsWith("https://"))) return "";
        return u.length() > 480 ? "" : u;
    }

    /** wraps an image url in a 512x512 square: crop = true fills the square (for art that is already square inside a wider frame), crop = false shows the WHOLE picture with dark bars */
    private static String fitSquare(String u, boolean crop) {
        try {
            String r = "https://wsrv.nl/?url=" + java.net.URLEncoder.encode(u, "UTF-8") + "&w=512&h=512&fit=" + (crop ? "cover" : "contain") + "&cbg=0b0b10&output=jpg&q=90";
            return r.length() > 480 ? u : r;
        } catch (Throwable t) { return u; }
    }

    // ---- real square album art (Apple / Deezer catalogue), looked up in the background ----
    private static final java.util.Map<String, String> ART = new java.util.concurrent.ConcurrentHashMap<String, String>();   // song -> cover url ("" = none found)
    private static final java.util.Set<String> ART_BUSY = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /** "COACH (Official Video) | New Punjabi Song" -> "coach" */
    private static String clean(String s) {
        return String.valueOf(s).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\(.*?\\)|\\[.*?\\]", " ").replaceAll("[|•].*$", " ")
                .replaceAll("\\b(ft|feat|featuring)\\b.*$", " ")
                .replaceAll("\\b(official|music|video|audio|lyrical|lyrics|full|song|hd|4k|topic|vevo)\\b", " ")
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    private static String words(String s) { return String.valueOf(s).toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim(); }

    /** one part of "Singer | Song | Label" is exactly the song name */
    private static boolean hasPart(String title, String name) {
        for (String part : String.valueOf(title).split("\\||•| - | – |: ")) if (clean(part).equals(name)) return true;
        return false;
    }

    /** uploaded by somebody else (no artist name anywhere): one part of the video title is exactly the song name AND the length is the same (3 s) */
    static boolean sameLength(String title, String track, long ms, long durMs) {
        String name = clean(track);
        if (name.isEmpty() || durMs <= 0 || ms <= 0 || Math.abs(ms - durMs) > 3000) return false;
        for (String part : String.valueOf(title).split("\\||•| - | – |: ")) if (clean(part).equals(name)) return true;
        return false;
    }

    /** is this catalogue entry the playing song? the title must match and at least one artist name must appear in what YouTube says */
    static boolean sameSong(String title, String artist, String track, String by) {
        String t = " " + clean(title) + " ", a = " " + clean(artist) + " ", name = clean(track), all = " " + words(title) + " ";
        if (name.isEmpty() || !(t.contains(" " + name + " ") || hasPart(title, name))) return false;
        for (String one : by.split(",|&| x | X ")) {
            String n = clean(one);
            if (!n.isEmpty() && (a.contains(" " + n + " ") || all.contains(" " + n + " "))) return true;
        }
        return false;
    }

    private static String get(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(4000); c.setReadTimeout(4000);
        try (java.io.InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    private static String findArt(String title, String artist, long durMs) throws Exception {
        String t = clean(title), a = clean(artist);
        String both = a.isEmpty() || t.contains(a) ? t : t + " " + a;
        String byLength = "";
        String[] p = String.valueOf(title).split("[|•]");
        String two = p.length > 1 ? (clean(p[0]) + " " + clean(p[1])).trim() : t;   // "Singer | Song | Label"
        for (String q : new java.util.LinkedHashSet<String>(java.util.Arrays.asList(both, t, two))) {   // full, song name alone (re-uploads), first two parts
            String term = java.net.URLEncoder.encode(q, "UTF-8");
            org.json.JSONArray r = new org.json.JSONObject(get("https://itunes.apple.com/search?media=music&entity=song&limit=15&country=IN&term=" + term)).getJSONArray("results");
            for (int i = 0; i < r.length(); i++) {
                org.json.JSONObject x = r.getJSONObject(i);
                String cover = x.optString("artworkUrl100").replace("100x100bb", "600x600bb");
                if (sameSong(title, artist, x.optString("trackName"), x.optString("artistName"))) return cover;
                if (byLength.isEmpty() && sameLength(title, x.optString("trackName"), x.optLong("trackTimeMillis"), durMs)) byLength = cover;
            }
            r = new org.json.JSONObject(get("https://api.deezer.com/search?limit=15&q=" + term)).getJSONArray("data");
            for (int i = 0; i < r.length(); i++) {
                org.json.JSONObject x = r.getJSONObject(i);
                String cover = x.getJSONObject("album").optString("cover_big");
                if (sameSong(title, artist, x.optString("title"), x.getJSONObject("artist").optString("name"))) return cover;
                if (byLength.isEmpty() && sameLength(title, x.optString("title"), x.optLong("duration") * 1000, durMs)) byLength = cover;
            }
        }
        return byLength;
    }

    /** official square cover of a song ("" = none). Blocking: call it from a background thread. Used by Discord, the notification and the lock screen. */
    static String cover(String title, String artist, long durMs) {
        String song = title + "\u0001" + artist;
        String c = ART.get(song);
        if (c != null) return c;
        try { c = findArt(title, artist, durMs); if (ART.size() > 200) ART.clear(); ART.put(song, c); return c; }
        catch (Throwable t) { Log.w(TAG, "cover lookup: " + t); return ""; }   // network problem: tried again next time
    }

    private static void lookUpArt(final String song, final String title, final String artist) {
        if (ART.containsKey(song) || !ART_BUSY.add(song)) return;
        final long len = pDur;
        new Thread(new Runnable() { @Override public void run() {
            String c = cover(title, artist, len);
            if (ART.containsKey(title + "\u0001" + artist)) ART.put(song, c);   // Discord looks it up under the SHORT name, the search used the full title
            ART_BUSY.remove(song);
            if (ART.containsKey(song)) H.post(new Runnable() { @Override public void run() { try { push(); } catch (Throwable ignore) {} } });
        } }).start();
    }

    /** the real cover of the playing song: key part 3 (the song's own thumbnail), then the url the app sent */
    private static String keyThumb() {
        try { String[] p = pKey.split("\\|", -1); if (p.length > 2) return absUrl(p[2]); } catch (Throwable ignore) {}
        return "";
    }

    private static void push() {
        if (!ready) return;
        if (pTitle.isEmpty() || !pPlaying) {
            H.removeCallbacks(PUSH_LATER); pendingPush = false;
            if (!"clear".equals(sentKey)) { sentKey = "clear"; nClear(); }
            return;
        }
        long start = pStamp - Math.max(0, pPos);
        long end = pDur > 0 ? start + pDur : 0;
        String id = videoId();
        String song = pTitle + "\u0001" + pArtist + "\u0001" + id;
        long now = System.currentTimeMillis();
        if (!song.equals(seenSong)) { seenSong = song; songSeenAt = now; }

        // cover priority: YouTube thumbnail > the song's own thumbnail (key) > url sent by the app > last good cover of THIS song > app logo (last resort)
        // v25.20: Discord always crops the big picture to a SQUARE from the centre, so a 16:9 video thumbnail (and hqdefault, which also has black bars)
        // showed only a middle strip. Now: square album art stays as it is, "- Topic" art is cropped from its own square, and every other
        // thumbnail is shown WHOLE (letterboxed inside the square) - like Spotify.
        String img = "";
        String kt = keyThumb();
        boolean sq = kt.contains("googleusercontent.com") || kt.contains("ggpht.com") || kt.contains("mzstatic.com");   // already a square cover
        boolean topic = pArtist != null && pArtist.toLowerCase().endsWith("- topic");
        final String ak = pTitle + "\u0001" + pArtist;
        lookUpArt(ak, rawTitle.length() > 0 ? rawTitle : pTitle, pArtist);
        String art = ART.get(ak);
        if (art == null && ART_BUSY.contains(ak) && now - songSeenAt < 3000) {   // give the real cover a moment
            if (!pendingPush) { pendingPush = true; H.postDelayed(PUSH_LATER, 700); }
            return;
        }
        if (art != null && !art.isEmpty()) img = art;                  // the official square album cover, like Spotify
        else if (sq) img = kt;
        else if (!id.isEmpty()) img = fitSquare("https://i.ytimg.com/vi/" + id + (topic ? "/hqdefault.jpg" : "/mqdefault.jpg"), true);   // no album art: fill the whole square from the middle, like the app does
        if (img.isEmpty() && !kt.isEmpty()) img = fitSquare(kt, true);
        if (img.isEmpty()) { String u = absUrl(pImage); if (!u.isEmpty()) img = fitSquare(u, true); }
        if (!img.isEmpty()) { goodSong = song; goodImg = img; }
        else if (song.equals(goodSong) && !goodImg.isEmpty()) img = goodImg;   // never fall back to the logo once this song had a real cover
        else img = SITE + "/static/pwa/icon-512.png";

        boolean fallback = img.endsWith("/static/pwa/icon-512.png");
        boolean seeked = Math.abs(start - lastStart) > 3000;   // small jitter of the position is NOT a seek
        String key = song + "\u0001" + img;
        if (key.equals(sentKey) && !seeked) return;

        // rate limit: send at most once per MIN_GAP_MS, the newest state is sent when the gap is over
        long wait = MIN_GAP_MS - (now - lastSendAt);
        if (wait > 0) {
            if (!pendingPush) { pendingPush = true; H.postDelayed(PUSH_LATER, wait); }
            return;
        }
        // a new song whose cover has not arrived yet: give it a moment instead of flashing the logo
        if (fallback && !song.equals(goodSong) && !sentKey.startsWith(song) && now - songSeenAt < 1500) {
            if (!pendingPush) { pendingPush = true; H.postDelayed(PUSH_LATER, 700); }
            return;
        }
        if (fallback && !pendingPush) { pendingPush = true; H.postDelayed(PUSH_LATER, 2500); }   // cover may still arrive: look again
        sentKey = key; lastSendAt = now; lastStart = start;
        String link = "";
        if (!id.isEmpty()) {
            try {
                link = LISTEN + "?id=" + id + "&t=" + java.net.URLEncoder.encode(cut(pTitle, 80), "UTF-8") + "&a=" + java.net.URLEncoder.encode(cut(pArtist, 60), "UTF-8");
            } catch (Throwable t) { link = LISTEN + "?id=" + id; }
        }
        nSetActivity(pTitle, pArtist, img, start, end, link, link.isEmpty() ? "" : link + "&alb=1");   // v25.21: button 2 = Album of this song
    }

    // ---- called from native ----
    public static void onStatus(String a, String b, long status) {
        ready = status == 3;
        Log.i(TAG, "client status " + status + " error " + a);
        if (ready) toast("connected - status will show");
        else if (a != null && !a.isEmpty() && !"0".equals(a)) toast("connection error " + a + " (status " + status + ")");
        if (ready) { refreshTried = false; sentKey = ""; lastSendAt = 0; push(); }
        // disconnected with an error: the saved token may be dead -> try one refresh
        else if (status == 0 && a != null && !"0".equals(a) && !refreshTried && !refresh.isEmpty()) {
            refreshTried = true;
            H.post(new Runnable() { @Override public void run() { try { nRefresh(refresh); } catch (Throwable ignore) {} } });
        }
        // disconnected WITHOUT an error (network drop etc.): the old code never connected again until the app process was killed
        else if (status == 0 && !access.isEmpty()) {
            H.postDelayed(new Runnable() { @Override public void run() { if (!ready) reconnect(); } }, 5000);
        }
    }
    public static void onToken(String acc, String ref, long expiresIn) {
        authRunning = false;
        toast("login OK");
        access = acc; refresh = ref;
        sp().edit().putString("access", acc).putString("refresh", ref).putLong("exp", System.currentTimeMillis() + expiresIn * 1000L).apply();
        nConnect(acc);
    }
    public static void onAuthFail(String why, String b, long isRefresh) {
        authRunning = false;
        Log.w(TAG, "auth failed: " + why);
        toast("login failed: " + why);
        if (isRefresh == 1) { access = ""; refresh = ""; sp().edit().remove("access").remove("refresh").apply(); lastAuthTry = 0; maybeAuthorize(); }
    }
    public static void onPresence(String error, String b, long success) {
        toast(success == 1 ? "song sent to Discord" : "song rejected: " + error);
    }
    public static void onExpired(String a, String b, long n) {
        if (!refresh.isEmpty()) nRefresh(refresh);
        else { access = ""; sp().edit().remove("access").apply(); }
    }
}
