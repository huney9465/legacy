// Legacy Music - Discord Rich Presence bridge (JNI -> Discord Social SDK).  Java side: com.legacymusic.app.DiscordPresence
#include <jni.h>
#include <android/log.h>
#include <memory>
#include <string>
#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#define TAG "LMPresence"
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

static JavaVM* gVm = nullptr;
static jclass gCls = nullptr;                       // com.legacymusic.app.DiscordPresence (global ref)
static std::shared_ptr<discordpp::Client> gClient;
static std::shared_ptr<discordpp::AuthorizationCodeVerifier> gVerifier;
static uint64_t gApp = 0;

static JNIEnv* env_() {
    JNIEnv* e = nullptr;
    if (gVm->GetEnv((void**)&e, JNI_VERSION_1_6) != JNI_OK) gVm->AttachCurrentThread(&e, nullptr);
    return e;
}
static void cb_str(const char* method, const std::string& a, const std::string& b, long long n) {
    JNIEnv* e = env_();
    jmethodID m = e->GetStaticMethodID(gCls, method, "(Ljava/lang/String;Ljava/lang/String;J)V");
    if (!m) { e->ExceptionClear(); return; }
    jstring ja = e->NewStringUTF(a.c_str()), jb = e->NewStringUTF(b.c_str());
    e->CallStaticVoidMethod(gCls, m, ja, jb, (jlong)n);
    if (e->ExceptionCheck()) e->ExceptionClear();
    e->DeleteLocalRef(ja); e->DeleteLocalRef(jb);
}
static std::string S(JNIEnv* e, jstring s) {
    if (!s) return "";
    const char* c = e->GetStringUTFChars(s, nullptr);
    std::string r = c ? c : "";
    if (c) e->ReleaseStringUTFChars(s, c);
    return r;
}

extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*) {}
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) { gVm = vm; return JNI_VERSION_1_6; }

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nInit(JNIEnv* e, jclass cls, jlong appId) {
    if (gClient) return;
    gCls = (jclass)e->NewGlobalRef(cls);
    gApp = (uint64_t)appId;
    gClient = std::make_shared<discordpp::Client>();
    gClient->SetApplicationId(gApp);
    gClient->SetStatusChangedCallback([](discordpp::Client::Status s, discordpp::Client::Error err, int32_t d) {
        LOG("status=%d error=%d detail=%d", (int)s, (int)err, (int)d);
        cb_str("onStatus", std::to_string((int)err), "", (long long)(int)s);
    });
    gClient->SetTokenExpirationCallback([]() { cb_str("onExpired", "", "", 0); });
    LOG("client created for app %llu", (unsigned long long)gApp);
}

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nTick(JNIEnv*, jclass) { discordpp::RunCallbacks(); }

// opens the Discord login page (browser / Discord app). Result -> DiscordPresence.onToken(access, refresh, expiresIn)
extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nAuthorize(JNIEnv*, jclass) {
    if (!gClient) return;
    gVerifier = std::make_shared<discordpp::AuthorizationCodeVerifier>(gClient->CreateAuthorizationCodeVerifier());
    discordpp::AuthorizationArgs args{};
    args.SetClientId(gApp);
    args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(gVerifier->Challenge());
    gClient->Authorize(args, [](discordpp::ClientResult r, std::string code, std::string redirectUri) {
        if (!r.Successful()) { LOG("authorize failed: %s", r.Error().c_str()); cb_str("onAuthFail", r.Error(), "", 0); return; }
        gClient->GetToken(gApp, code, gVerifier->Verifier(), redirectUri,
            [](discordpp::ClientResult r2, std::string access, std::string refresh, discordpp::AuthorizationTokenType, int32_t exp, std::string) {
                if (!r2.Successful()) { LOG("token failed: %s", r2.Error().c_str()); cb_str("onAuthFail", r2.Error(), "", 0); return; }
                cb_str("onToken", access, refresh, exp);
            });
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nRefresh(JNIEnv* e, jclass, jstring refresh) {
    if (!gClient) return;
    gClient->RefreshToken(gApp, S(e, refresh),
        [](discordpp::ClientResult r, std::string access, std::string refresh2, discordpp::AuthorizationTokenType, int32_t exp, std::string) {
            if (!r.Successful()) { LOG("refresh failed: %s", r.Error().c_str()); cb_str("onAuthFail", "refresh", "", 1); return; }
            cb_str("onToken", access, refresh2, exp);
        });
}

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nConnect(JNIEnv* e, jclass, jstring token) {
    if (!gClient) return;
    gClient->UpdateToken(discordpp::AuthorizationTokenType::Bearer, S(e, token), [](discordpp::ClientResult r) {
        if (!r.Successful()) { LOG("UpdateToken failed: %s", r.Error().c_str()); return; }
        gClient->Connect();
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nSetActivity(JNIEnv* e, jclass, jstring title, jstring artist, jstring image,
                                                       jlong startMs, jlong endMs, jstring songUrl, jstring mainUrl) {
    if (!gClient) return;
    discordpp::Activity a;
    a.SetType(discordpp::ActivityTypes::Listening);
    a.SetName("Legacy Music");
    a.SetDetails(S(e, title));
    a.SetState(S(e, artist));
    a.SetSupportedPlatforms(discordpp::ActivityGamePlatforms::Android);
    if (startMs > 0) {
        discordpp::ActivityTimestamps ts;
        ts.SetStart((uint64_t)startMs);
        if (endMs > startMs) ts.SetEnd((uint64_t)endMs);
        a.SetTimestamps(ts);
    }
    std::string img = S(e, image);
    {   // big picture + the third line of the card: only "Legacy Music" (v25.21; "owned by" is shown when the app is opened)
        discordpp::ActivityAssets as;
        if (!img.empty()) as.SetLargeImage(img);
        as.SetLargeText("Legacy Music");
        a.SetAssets(as);
    }
    std::string su = S(e, songUrl), mu = S(e, mainUrl);
    if (!su.empty()) { discordpp::ActivityButton b1; b1.SetLabel("Play on Legacy Music"); b1.SetUrl(su); a.AddButton(b1); }
    // v25.21: no more "Listen Along" button; the second button (mainUrl = the song link with &alb=1) opens the song's album
    if (!mu.empty()) { discordpp::ActivityButton b2; b2.SetLabel("\xF0\x9F\x92\xBF Album"); b2.SetUrl(mu); a.AddButton(b2); }
    gClient->UpdateRichPresence(std::move(a), [](discordpp::ClientResult r) {
        LOG("UpdateRichPresence: %s %s", r.Successful() ? "ok" : "FAILED", r.Successful() ? "" : r.Error().c_str());
        cb_str("onPresence", r.Successful() ? "" : r.Error(), "", r.Successful() ? 1 : 0);
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_legacymusic_app_DiscordPresence_nClear(JNIEnv*, jclass) { if (gClient) gClient->ClearRichPresence(); }
