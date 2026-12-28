#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>
#include <jni.h>
#include <memory>
#include <cstdint>
#include <optional>
#include <queue>
#include <string>
#include <utility>

namespace {
std::shared_ptr<discordpp::Client> client;
std::queue<std::string> results;
uint64_t sessionGeneration = 0;
uint64_t applicationId = 0;
bool linking = false;
std::string refreshToken;
std::string pendingAccessToken;
std::string pendingRefreshToken;
int32_t pendingExpiresIn = 0;

std::string javaString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return result;
}

bool current(uint64_t generation) {
    return client && linking && generation == sessionGeneration;
}

void queueLinkedAvatar(uint64_t generation) {
    if (!current(generation)) return;
    auto user = client->GetCurrentUserV2();
    if (!user) return;
    const auto url = user->AvatarUrl(discordpp::UserHandle::AvatarType::Png,
                                     discordpp::UserHandle::AvatarType::Png);
    if (!url.empty()) results.push("AUTH_AVATAR:" + url);
}

void updateLinkedToken(uint64_t generation, const std::string& token) {
    if (!current(generation)) return;
    client->FetchCurrentUser(discordpp::AuthorizationTokenType::Bearer, token,
        [generation](discordpp::ClientResult result, uint64_t, std::string name) {
            if (current(generation) && result.Successful()) results.push("AUTH_USER:" + name);
        });
    client->UpdateToken(discordpp::AuthorizationTokenType::Bearer, token,
        [generation](discordpp::ClientResult result) {
            if (!current(generation)) return;
            if (!result.Successful()) {
                results.push("AUTH_ERROR:Discord rejected the account token.");
                return;
            }
            if (client->GetStatus() != discordpp::Client::Status::Ready) client->Connect();
        });
}

void acceptTokens(uint64_t generation, discordpp::ClientResult result, std::string access,
                  std::string refresh, discordpp::AuthorizationTokenType, int32_t expiresIn,
                  std::string) {
    if (!current(generation)) return;
    if (!result.Successful() || access.empty() || refresh.empty() || expiresIn <= 0) {
        results.push("AUTH_ERROR:Discord could not exchange or refresh the account token. Check the application settings and try linking again.");
        return;
    }
    refreshToken = refresh;
    pendingAccessToken = access;
    pendingRefreshToken = refresh;
    pendingExpiresIn = expiresIn;
    results.push("AUTH_TOKENS");
    updateLinkedToken(generation, access);
}

void refreshLinkedToken(uint64_t generation) {
    if (!current(generation) || refreshToken.empty()) return;
    client->RefreshToken(applicationId, refreshToken,
        [generation](discordpp::ClientResult result, std::string access, std::string refresh,
                     discordpp::AuthorizationTokenType type, int32_t expiresIn, std::string scopes) {
            acceptTokens(generation, result, std::move(access), std::move(refresh), type, expiresIn, std::move(scopes));
        });
}

void prepareLinkedClient(uint64_t generation) {
    linking = true;
    client->SetStatusChangedCallback([generation](discordpp::Client::Status status, discordpp::Client::Error, int32_t detail) {
        if (!current(generation)) return;
        if (status == discordpp::Client::Status::Ready) {
            results.push("AUTH_READY");
            queueLinkedAvatar(generation);
        }
        else if (status == discordpp::Client::Status::Disconnected && detail != 0)
            results.push("AUTH_ERROR:Discord SDK disconnected (code " + std::to_string(detail) + ").");
    });
    client->SetTokenExpirationCallback([generation]() { refreshLinkedToken(generation); });
    client->SetUserUpdatedCallback([generation](uint64_t userId) {
        if (!current(generation)) return;
        auto user = client->GetCurrentUserV2();
        if (user && user->Id() == userId) queueLinkedAvatar(generation);
    });
}

std::string text(JNIEnv* env, jobjectArray values, int index) {
    auto value = static_cast<jstring>(env->GetObjectArrayElement(values, index));
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    env->DeleteLocalRef(value);
    return result;
}

std::string hoverText(JNIEnv* env, jobjectArray values, int index) {
    auto value = static_cast<jstring>(env->GetObjectArrayElement(values, index));
    if (!value) return {};
    const auto length = env->GetStringLength(value);
    env->DeleteLocalRef(value);
    return length >= 2 && length <= 128 ? text(env, values, index) : std::string{};
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeStart(JNIEnv*, jobject, jlong appId) {
    if (client) return;
    client = std::make_shared<discordpp::Client>();
    applicationId = static_cast<uint64_t>(appId);
    client->SetApplicationId(static_cast<uint64_t>(appId));
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeBeginLink(JNIEnv*, jobject) {
    if (!client) return;
    const auto generation = ++sessionGeneration;
    client->ClearRichPresence();
    prepareLinkedClient(generation);
    auto verifier = client->CreateAuthorizationCodeVerifier();
    discordpp::AuthorizationArgs args;
    args.SetClientId(applicationId);
    args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier.Challenge());
    client->Authorize(args, [generation, secret = verifier.Verifier()](discordpp::ClientResult result, std::string code, std::string redirect) {
        if (!current(generation)) return;
        if (!result.Successful() || code.empty()) {
            results.push("AUTH_ERROR:Discord authorization was canceled or failed. Check the mobile redirect and try again.");
            return;
        }
        client->GetToken(applicationId, code, secret, redirect,
            [generation](discordpp::ClientResult tokenResult, std::string access, std::string refresh,
                         discordpp::AuthorizationTokenType type, int32_t expiresIn, std::string scopes) {
                acceptTokens(generation, tokenResult, std::move(access), std::move(refresh), type, expiresIn, std::move(scopes));
            });
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeResumeLink(
    JNIEnv* env, jobject, jstring access, jstring refresh, jboolean shouldRefresh) {
    if (!client) return;
    const auto generation = ++sessionGeneration;
    prepareLinkedClient(generation);
    refreshToken = javaString(env, refresh);
    if (shouldRefresh) refreshLinkedToken(generation);
    else updateLinkedToken(generation, javaString(env, access));
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeTakeAccountTokens(JNIEnv* env, jobject) {
    if (pendingAccessToken.empty()) return nullptr;
    auto result = env->NewObjectArray(3, env->FindClass("java/lang/String"), nullptr);
    env->SetObjectArrayElement(result, 0, env->NewStringUTF(pendingAccessToken.c_str()));
    env->SetObjectArrayElement(result, 1, env->NewStringUTF(pendingRefreshToken.c_str()));
    env->SetObjectArrayElement(result, 2, env->NewStringUTF(std::to_string(pendingExpiresIn).c_str()));
    pendingAccessToken.clear();
    pendingRefreshToken.clear();
    pendingExpiresIn = 0;
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeUpdate(
    JNIEnv* env, jobject, jobjectArray values, jlong start, jlong end, jlong requestId) {
    if (!client) return;
    discordpp::Activity activity;
    activity.SetType(discordpp::ActivityTypes::Playing);
    activity.SetName(text(env, values, 0));
    auto details = text(env, values, 1);
    auto state = text(env, values, 2);
    if (!details.empty()) activity.SetDetails(details);
    else activity.SetDetails(std::nullopt);
    if (!state.empty()) activity.SetState(state);
    else activity.SetState(std::nullopt);
    discordpp::ActivityAssets assets;
    auto largeImage = text(env, values, 3);
    auto largeText = hoverText(env, values, 4);
    auto smallImage = text(env, values, 5);
    auto smallText = hoverText(env, values, 6);
    if (!largeImage.empty()) assets.SetLargeImage(largeImage);
    if (!largeText.empty()) assets.SetLargeText(largeText);
    if (!smallImage.empty()) assets.SetSmallImage(smallImage);
    if (!smallText.empty()) assets.SetSmallText(smallText);
    activity.SetAssets(assets);
    if (start > 0 || end > 0) {
        discordpp::ActivityTimestamps timestamps;
        if (start > 0) timestamps.SetStart(start);
        if (end > 0) timestamps.SetEnd(end);
        activity.SetTimestamps(timestamps);
    }
    for (int i = 7; i < 11; i += 2) {
        auto label = text(env, values, i);
        auto url = text(env, values, i + 1);
        if (!label.empty() && !url.empty()) {
            discordpp::ActivityButton button;
            button.SetLabel(label);
            button.SetUrl(url);
            activity.AddButton(button);
        }
    }
    client->UpdateRichPresence(activity, [requestId](discordpp::ClientResult result) {
        results.push(std::to_string(requestId) + ":" +
            (result.Successful() ? "OK" : result.Error()));
    });
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeClear(JNIEnv*, jobject) {
    if (client) client->ClearRichPresence();
}

extern "C" JNIEXPORT void JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativeStop(JNIEnv*, jobject) {
    ++sessionGeneration;
    linking = false;
    if (client) client->ClearRichPresence();
    client.reset();
    refreshToken.clear();
    pendingAccessToken.clear();
    pendingRefreshToken.clear();
    pendingExpiresIn = 0;
    while (!results.empty()) results.pop();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_chevstrap_rbx_integrations_DiscordSocialPresence_nativePoll(JNIEnv* env, jobject) {
    discordpp::RunCallbacks();
    if (results.empty()) return nullptr;
    auto result = results.front();
    results.pop();
    return env->NewStringUTF(result.c_str());
}
