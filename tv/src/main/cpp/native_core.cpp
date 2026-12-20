#include <jni.h>
#include <algorithm>
#include <cctype>
#include <cstdint>
#include <cstddef>
#include <string>

#ifdef GENTV_HAS_RUST
extern "C" {
uint32_t gentv_core_version();
int32_t gentv_search_score(const char* query, const char* label);
uint32_t gentv_profile_accent(int32_t profile);
int32_t gentv_tile_scale_percent(uint8_t focused);
}
#endif

namespace {
#ifndef GENTV_HAS_RUST
std::string lower_ascii(std::string value) {
    std::transform(value.begin(), value.end(), value.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return value;
}
int search_score(const std::string& query_raw, const std::string& label_raw) {
    const std::string q = lower_ascii(query_raw);
    const std::string label = lower_ascii(label_raw);
    if (q.empty() || label.empty()) return 0;
    if (label == q) return 1000;
    if (label.rfind(q, 0) == 0) return 800 - static_cast<int>(std::min(label.size(), std::size_t{200}));
    const auto found = label.find(q);
    if (found != std::string::npos) return 500 - static_cast<int>(std::min(found, std::size_t{400}));
    size_t at = 0;
    int score = 0;
    for (const char c : q) {
        const auto next = label.find(c, at);
        if (next == std::string::npos) return 0;
        score += 40 - static_cast<int>(std::min(next - at, std::size_t{39}));
        at = next + 1;
    }
    return std::max(score, 1);
}
#endif
std::string from_java(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jint JNICALL
Java_com_gen_tvos27_NativeCore_nativeSearchScore(JNIEnv* env, jobject, jstring query, jstring label) {
    const auto q = from_java(env, query);
    const auto item = from_java(env, label);
#ifdef GENTV_HAS_RUST
    return static_cast<jint>(gentv_search_score(q.c_str(), item.c_str()));
#else
    return static_cast<jint>(search_score(q, item));
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_gen_tvos27_NativeCore_nativeProfileAccent(JNIEnv*, jobject, jint profile) {
#ifdef GENTV_HAS_RUST
    return static_cast<jint>(gentv_profile_accent(profile));
#else
    if (profile == 1) return static_cast<jint>(0xFF71B7D0u);
    if (profile == 2) return static_cast<jint>(0xFFB79BDDu);
    return static_cast<jint>(0xFFE5B85Cu);
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_gen_tvos27_NativeCore_nativeTileScalePercent(JNIEnv*, jobject, jboolean focused) {
#ifdef GENTV_HAS_RUST
    return static_cast<jint>(gentv_tile_scale_percent(focused ? 1 : 0));
#else
    return focused ? 107 : 100;
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_gen_tvos27_NativeCore_nativeVersion(JNIEnv*, jobject) {
#ifdef GENTV_HAS_RUST
    return static_cast<jint>(gentv_core_version());
#else
    return 27000001;
#endif
}
