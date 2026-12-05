// SPDX-License-Identifier: GPL-3.0-only
#include <jni.h>
#include <cstdlib>
#include <string>
#include <utility>
#include <vector>
#include "swipekb/swipe_engine.hpp"
#include "swipekb/swipe_layout.hpp"

using namespace swipekb;

namespace {
std::string bytes(JNIEnv *env, jbyteArray a) {
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, s.size(), reinterpret_cast<jbyte *>(s.data()));
    return s;
}
}

#define SWIPE_FN(type, name) extern "C" JNIEXPORT type JNICALL Java_helium314_keyboard_latin_gesture_SwipeDecoder_##name

// labels: one code point per key; boxes: cx, cy, half width, half height per key; words: "word\tfrequency\n" lines
SWIPE_FN(jlong, nativeCreate)(JNIEnv *env, jobject, jbyteArray modelPath, jintArray labels, jfloatArray boxes, jbyteArray words) {
    const int n = env->GetArrayLength(labels);
    if (n == 0 || env->GetArrayLength(boxes) != 4 * n) return 0;
    std::vector<jint> l(n);
    std::vector<jfloat> b(4 * n);
    env->GetIntArrayRegion(labels, 0, n, l.data());
    env->GetFloatArrayRegion(boxes, 0, 4 * n, b.data());
    std::vector<SwipeKey> keys;
    for (int i = 0; i < n; ++i) keys.push_back({char32_t(l[i]), b[4 * i], b[4 * i + 1], b[4 * i + 2], b[4 * i + 3]});
    std::vector<std::pair<std::string, int>> list;
    const std::string text = bytes(env, words);
    for (size_t start = 0, end; (end = text.find('\n', start)) != std::string::npos; start = end + 1) {
        const size_t tab = text.find('\t', start);
        if (tab == std::string::npos || tab > end) continue;
        list.emplace_back(text.substr(start, tab - start), std::atoi(text.c_str() + tab + 1));
    }
    auto *engine = new SwipeEngine();
    engine->setLayout(SwipeLayout(std::move(keys)));
    engine->setWords(list);
    if (!engine->loadModel(bytes(env, modelPath)) || !engine->ready()) {
        delete engine;
        return 0;
    }
    return reinterpret_cast<jlong>(engine);
}

// points: x, y (0..1 of the letter area), milliseconds per point. Returns the words best first, one per line.
SWIPE_FN(jbyteArray, nativeDecode)(JNIEnv *env, jobject, jlong handle, jfloatArray points, jfloat aspect, jint count) {
    auto *engine = reinterpret_cast<SwipeEngine *>(handle);
    std::vector<jfloat> p(env->GetArrayLength(points));
    env->GetFloatArrayRegion(points, 0, p.size(), p.data());
    std::vector<SwipePoint> trace;
    for (size_t i = 0; i + 2 < p.size(); i += 3) trace.push_back({p[i], p[i + 1], p[i + 2]});
    std::string out;
    const auto candidates = engine->decode(trace, aspect, count);
    for (const auto &c : candidates) {
        // "word<TAB>score relative to the best one, in nats (0 or less)"
        out += engine->lexicon().text(c.word);
        out += '\t';
        out += std::to_string(c.score - candidates.front().score);
        out += '\n';
    }
    jbyteArray result = env->NewByteArray(out.size());
    if (result) env->SetByteArrayRegion(result, 0, out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

SWIPE_FN(void, nativeDestroy)(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<SwipeEngine *>(handle);
}
