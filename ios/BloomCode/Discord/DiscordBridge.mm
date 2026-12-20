// BloomCode <-> Discord Social SDK bridge for iOS.
// Mirrors app/src/main/cpp/discord_bridge.cpp (Android) but adds the OAuth sign-in the iOS app needs, because the
// Discord app on iOS cannot be reached through a local RPC connection. Written against discordpp.h 1.11.25943.
#define DISCORDPP_IMPLEMENTATION
#import <discord_partner_sdk/discordpp.h>
#import "DiscordBridge.h"

#include <memory>
#include <string>

static NSString *ns(const std::string &s) { return [NSString stringWithUTF8String:s.c_str()] ?: @""; }
static std::string cpp(NSString *s) { return s ? std::string(s.UTF8String ?: "") : std::string(); }

// Discord limits text fields to 128 characters; cut on a UTF-8 boundary.
static std::string limitText(std::string v, size_t max) {
    if (v.size() <= max) return v;
    size_t cut = max;
    while (cut > 0 && (static_cast<unsigned char>(v[cut]) & 0xC0) == 0x80) --cut;
    v.resize(cut);
    return v;
}

@implementation DiscordBridge {
    std::shared_ptr<discordpp::Client> _client;
    uint64_t _appId;
    NSInteger _status;
}

+ (instancetype)shared {
    static DiscordBridge *s;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ s = [DiscordBridge new]; });
    return s;
}

- (NSInteger)status { return _status; }

- (BOOL)setupWithApplicationId:(uint64_t)applicationId {
    if (_client) return YES;
    @try {
        _appId = applicationId;
        _client = std::make_shared<discordpp::Client>();
        _client->SetApplicationId(applicationId);
        __weak DiscordBridge *weak = self;
        _client->SetStatusChangedCallback([weak](discordpp::Client::Status status, discordpp::Client::Error error, int32_t detail) {
            DiscordBridge *me = weak;
            if (!me) return;
            me->_status = static_cast<NSInteger>(status);
            NSString *err = nil;
            if (error != discordpp::Client::Error::None) {
                err = [NSString stringWithFormat:@"%s (%d)", discordpp::Client::ErrorToString(error).c_str(), detail];
            }
            void (^h)(NSInteger, NSString *) = me.statusHandler;
            if (h) h(me->_status, err);
        });
        return YES;
    } @catch (...) {
        _client.reset();
        return NO;
    }
}

- (void)signInWithCompletion:(void (^)(NSString *, NSString *, NSInteger, NSString *))completion {
    if (!_client) { completion(nil, nil, 0, @"Discord SDK not started"); return; }
    auto client = _client;
    uint64_t appId = _appId;
    auto verifier = std::make_shared<discordpp::AuthorizationCodeVerifier>(client->CreateAuthorizationCodeVerifier());
    discordpp::AuthorizationArgs args{};
    args.SetClientId(appId);
    args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier->Challenge());
    client->Authorize(args, [client, appId, verifier, completion](discordpp::ClientResult result, std::string code, std::string redirectUri) {
        if (!result.Successful()) { completion(nil, nil, 0, ns(result.Error())); return; }
        client->GetToken(appId, code, verifier->Verifier(), redirectUri,
            [completion](discordpp::ClientResult r, std::string access, std::string refresh, discordpp::AuthorizationTokenType, int32_t expiresIn, std::string) {
                if (!r.Successful()) { completion(nil, nil, 0, ns(r.Error())); return; }
                completion(ns(access), ns(refresh), expiresIn, nil);
            });
    });
}

- (void)refreshWithToken:(NSString *)refreshToken completion:(void (^)(NSString *, NSString *, NSInteger, NSString *))completion {
    if (!_client) { completion(nil, nil, 0, @"Discord SDK not started"); return; }
    _client->RefreshToken(_appId, cpp(refreshToken),
        [completion](discordpp::ClientResult r, std::string access, std::string refresh, discordpp::AuthorizationTokenType, int32_t expiresIn, std::string) {
            if (!r.Successful()) { completion(nil, nil, 0, ns(r.Error())); return; }
            completion(ns(access), ns(refresh), expiresIn, nil);
        });
}

- (void)fetchUserWithToken:(NSString *)accessToken completion:(void (^)(NSString *, NSString *))completion {
    if (!_client) { completion(nil, @"Discord SDK not started"); return; }
    _client->FetchCurrentUser(discordpp::AuthorizationTokenType::Bearer, cpp(accessToken),
        [completion](discordpp::ClientResult r, uint64_t, std::string name) {
            if (!r.Successful()) { completion(nil, ns(r.Error())); return; }
            completion(ns(name), nil);
        });
}

- (void)connectWithToken:(NSString *)accessToken completion:(void (^)(NSString *))completion {
    if (!_client) { completion(@"Discord SDK not started"); return; }
    auto client = _client;
    client->UpdateToken(discordpp::AuthorizationTokenType::Bearer, cpp(accessToken), [client, completion](discordpp::ClientResult r) {
        if (!r.Successful()) { completion(ns(r.Error())); return; }
        client->Connect();
        completion(nil);
    });
}

- (void)disconnect {
    if (!_client) return;
    _client->ClearRichPresence();
    _client->Disconnect();
}

- (void)updateWithDetails:(NSString *)details state:(NSString *)state largeImage:(NSString *)largeImage
                largeText:(NSString *)largeText smallImage:(NSString *)smallImage smallText:(NSString *)smallText
              startMillis:(int64_t)startMillis completion:(void (^)(NSString *))completion {
    if (!_client) { if (completion) completion(@"Discord SDK not started"); return; }
    @try {
        discordpp::Activity activity{};
        activity.SetName("BloomCode");
        activity.SetType(discordpp::ActivityTypes::Playing);
        activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::Name);
        const std::string d = limitText(cpp(details), 128);
        const std::string s = limitText(cpp(state), 128);
        constexpr const char *RELEASES_URL = "https://github.com/guyincrown/BloomCode/releases/";
        // Discord rejects 1-character strings.
        if (d.size() >= 2) { activity.SetDetails(d); activity.SetDetailsUrl(std::string(RELEASES_URL)); }
        if (s.size() >= 2) { activity.SetState(s); activity.SetStateUrl(std::string(RELEASES_URL)); }
        if (startMillis > 0) {
            discordpp::ActivityTimestamps ts{};
            ts.SetStart(static_cast<uint64_t>(startMillis));
            activity.SetTimestamps(ts);
        }
        discordpp::ActivityAssets assets{};
        const std::string large = cpp(largeImage), small = cpp(smallImage);
        if (!large.empty()) {
            assets.SetLargeImage(large);
            const std::string lt = limitText(cpp(largeText), 128);
            if (lt.size() >= 2) assets.SetLargeText(lt);
        }
        if (!small.empty()) {
            assets.SetSmallImage(small);
            const std::string st = limitText(cpp(smallText), 128);
            if (st.size() >= 2) assets.SetSmallText(st);
        }
        activity.SetAssets(assets);
        discordpp::ActivityButton button;
        button.SetLabel("Website");
        button.SetUrl("https://bloomcodeapp.vercel.app/");
        activity.AddButton(std::move(button));
        _client->UpdateRichPresence(std::move(activity), [completion](discordpp::ClientResult r) {
            if (completion) completion(r.Successful() ? nil : ns(r.Error()));
        });
    } @catch (...) {
        if (completion) completion(@"Presence update failed");
    }
}

- (void)clearPresence {
    if (_client) _client->ClearRichPresence();
}

- (void)runCallbacks {
    discordpp::RunCallbacks();
}

@end
