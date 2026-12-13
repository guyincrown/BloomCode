// BloomCode <-> Discord Social SDK bridge.
// Every call used here exists in discordpp.h from the supplied discord_partner_sdk.aar:
//   Client::SetApplicationId, Client::IsDiscordAppInstalled, Client::UpdateRichPresence, Client::ClearRichPresence,
//   Activity::{SetName,SetType,SetStatusDisplayType,SetDetails,SetState,SetTimestamps,SetAssets},
//   Activity::{SetDetailsUrl,SetStateUrl}, ActivityAssets::{SetLargeImage,SetLargeText,SetSmallImage,SetSmallText}, ActivityTimestamps::SetStart, RunCallbacks.
// Kotlin (rpc/RpcManager.kt) owns all policy: what to show, privacy, throttling, session timers.
#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <utility>

namespace {
constexpr const char* TAG = "BloomDiscordNative";
constexpr const char* APP_NAME = "BloomCode";

std::shared_ptr<discordpp::Client> gClient;
std::mutex gMutex;
std::atomic<int> gLastResult{0};   // 0 none/pending, 1 success, 2 failure
std::atomic<int> gInstalled{-1};   // -1 unknown, 0 no, 1 yes

std::string fromJString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return result;
}

// Discord limits text fields to 128 characters; cut on a UTF-8 boundary.
std::string limitText(std::string value, size_t max) {
    if (value.size() <= max) return value;
    size_t cut = max;
    while (cut > 0 && (static_cast<unsigned char>(value[cut]) & 0xC0) == 0x80) --cut;
    value.resize(cut);
    return value;
}

std::shared_ptr<discordpp::Client> client() {
    std::lock_guard<std::mutex> lock(gMutex);
    return gClient;
}
}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_initialize(JNIEnv*, jobject, jlong applicationId) {
    std::lock_guard<std::mutex> lock(gMutex);
    try {
        if (!gClient) {
            gClient = std::make_shared<discordpp::Client>();
            gClient->AddLogCallback(
                [](std::string message, discordpp::LoggingSeverity severity) {
                    __android_log_print(severity == discordpp::LoggingSeverity::Error ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN,
                                        TAG, "SDK: %s", message.c_str());
                },
                discordpp::LoggingSeverity::Warning);
        }
        gClient->SetApplicationId(static_cast<uint64_t>(applicationId));
        gClient->IsDiscordAppInstalled([](bool installed) { gInstalled.store(installed ? 1 : 0); });
        return JNI_TRUE;
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "SDK initialization failed");
        gClient.reset();
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_update(JNIEnv* env, jobject, jstring details, jstring state,
                                                 jstring largeImage, jstring largeText,
                                                 jstring smallImage, jstring smallText, jlong startMillis) {
    auto c = client();
    if (!c) return;
    try {
        discordpp::Activity activity{};
        activity.SetName(APP_NAME);
        activity.SetType(discordpp::ActivityTypes::Playing);
        activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::Name);
        const std::string d = limitText(fromJString(env, details), 128);
        const std::string s = limitText(fromJString(env, state), 128);
        // Discord rejects 1-character strings.
        // Clicking the activity text opens BloomCode's releases page.
        constexpr const char* RELEASES_URL = "https://github.com/guyincrown/BloomCode/releases/";
        if (d.size() >= 2) { activity.SetDetails(d); activity.SetDetailsUrl(std::string(RELEASES_URL)); }
        if (s.size() >= 2) { activity.SetState(s); activity.SetStateUrl(std::string(RELEASES_URL)); }

        if (startMillis > 0) {
            discordpp::ActivityTimestamps timestamps{};
            timestamps.SetStart(static_cast<uint64_t>(startMillis));
            activity.SetTimestamps(timestamps);
        }

        discordpp::ActivityAssets assets{};
        const std::string large = fromJString(env, largeImage);
        const std::string small = fromJString(env, smallImage);
        if (!large.empty()) {
            assets.SetLargeImage(large);
            const std::string lt = limitText(fromJString(env, largeText), 128);
            if (lt.size() >= 2) assets.SetLargeText(lt);
        }
        if (!small.empty()) {
            assets.SetSmallImage(small);
            const std::string st = limitText(fromJString(env, smallText), 128);
            if (st.size() >= 2) assets.SetSmallText(st);
        }
        activity.SetAssets(assets);

        // BloomCode website link shown as a Discord Rich Presence button.
        discordpp::ActivityButton websiteButton;
        websiteButton.SetLabel("Website");
        websiteButton.SetUrl("https://guyincrown.github.io/BloomCode/");
        activity.AddButton(std::move(websiteButton));

        gLastResult.store(0);
        c->UpdateRichPresence(std::move(activity), [](discordpp::ClientResult result) {
            if (result.Successful()) {
                gLastResult.store(1);
            } else {
                gLastResult.store(2);
                __android_log_print(ANDROID_LOG_WARN, TAG, "Rich Presence update failed: %s", result.Error().c_str());
            }
        });
    } catch (...) {
        gLastResult.store(2);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_clear(JNIEnv*, jobject) {
    auto c = client();
    if (c) c->ClearRichPresence();
    gLastResult.store(0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_runCallbacks(JNIEnv*, jobject) {
    discordpp::RunCallbacks();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_lastResult(JNIEnv*, jobject) { return gLastResult.load(); }

extern "C" JNIEXPORT jint JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_discordInstalled(JNIEnv*, jobject) { return gInstalled.load(); }

extern "C" JNIEXPORT void JNICALL
Java_com_bloomcode_ide_rpc_DiscordNative_shutdown(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gMutex);
    if (gClient) {
        gClient->ClearRichPresence();
        gClient.reset();
    }
    gLastResult.store(0);
}
