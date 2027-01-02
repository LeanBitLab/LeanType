// SPDX-License-Identifier: GPL-3.0-only
#include <algorithm>
#include <cassert>
#include <random>
#include <climits>
#include <jni.h>

#include "suggest/core/layout/proximity_info.h"
#include "suggest/core/layout/proximity_info_state.h"

using namespace latinime;

int main() {
    // One empty grid cell. No neighboring keys can account for a proximity match.
    JNINativeInterface_ functions = {};
    functions.GetArrayLength = [](JNIEnv *, jarray) -> jsize { return MAX_PROXIMITY_CHARS_SIZE; };
    JNIEnv env = {&functions};
    ProximityInfo info(&env, 64, 64, 1, 1, 64, 64, nullptr, 0, nullptr, nullptr, nullptr,
            nullptr, nullptr, nullptr, nullptr, nullptr);
    ProximityInfoState state;
    const int coords[] = {NOT_A_COORDINATE};
    const int codes[] = {'h'};
    const std::vector<int> locale{'e', 'n'};
    const auto type = [&](const int *directions) {
        state.initInputParams(0, 1.f, &info, codes, 1, coords, coords, nullptr, nullptr,
                false, &locale, directions);
    };

    int row[SuggestOptions::DIRECTION_STRIDE] = {'h' | (1 << 30), U'é' | (51 << 21)};
    type(row);
    assert(state.getProximityType(0, U'É', true) == PROXIMITY_CHAR);
    assert(state.getProximityType(0, 'e', true) == PROXIMITY_CHAR);
    assert(state.getProximityType(0, 'o', true) == SUBSTITUTION_CHAR);
    assert(state.getPointToKeyLength(0, 'e') == 51.f / 255);

    // The centered flag is a Kotlin confidence hint only. Unknown bits still reject a row.
    row[0] |= 1 << 21;
    type(row);
    assert(state.getPointToKeyLength(0, 'e') == 51.f / 255);
    row[0] |= 1 << 22;
    type(row);
    assert(state.getProximityType(0, 'e', true) != PROXIMITY_CHAR);
    row[0] = 'h' | (1 << 30);
    row[2] = 'e' | (21 << 21);
    type(row);
    assert(state.getPointToKeyLength(0, 'e') == 21.f / 255);
    type(nullptr);
    assert(state.getProximityType(0, 'e', true) != PROXIMITY_CHAR);

    // Full rows, malformed scalars and shortened option buffers. The layout stamp
    // must never be read as a replacement, even without a zero terminator.
    constexpr int stride = SuggestOptions::DIRECTION_STRIDE;
    for (int i = 1; i < stride - 1; ++i) row[i] = ('a' + i) | (50 << 21);
    row[stride - 1] = 'z' | (30 << 21);
    type(row);
    assert(state.getPointToKeyLength(0, 'a' + stride - 2) == 50.f / 255);
    assert(state.getProximityType(0, 'z', true) == SUBSTITUTION_CHAR);
    row[1] = 0xd800;
    row[2] = 0x110000;
    row[3] = INT_MIN | 'z';
    type(row);
    assert(state.getProximityType(0, 'z', true) == SUBSTITUTION_CHAR);
    row[1] = 'z' | (20 << 21);
    type(row);
    assert(!state.isContinuousSuggestionPossible());
    assert(state.getPointToKeyLength(0, 'z') == 20.f / 255);
    row[0] = 'g';
    type(row);
    assert(state.getProximityType(0, 'z', true) != PROXIMITY_CHAR);

    // Refresh cached alternatives even if the key and the primary stay the same.
    row[0] = 'h' | (1 << 30);
    row[1] = U'é' | (185 << 21);
    row[2] = 'e' | (186 << 21);
    row[3] = 0;
    row[4] = 'e' | (1 << 21);
    type(row);
    assert(state.getPointToKeyLength(0, 'e') == 185.f / 255);
    type(row);
    assert(state.isContinuousSuggestionPossible());
    // Grow a matching prefix, then change only the evidence for its first letter.
    const int pairCodes[] = {'h', 'i'};
    const int pairCoords[] = {NOT_A_COORDINATE, NOT_A_COORDINATE};
    int pair[2 * stride] = {};
    std::copy_n(row, stride, pair);
    pair[stride] = 'i' | (1 << 30);
    pair[stride + 1] = 'o' | (29 << 21);
    const auto typePair = [&] {
        state.initInputParams(0, 1.f, &info, pairCodes, 2, pairCoords, pairCoords, nullptr,
                nullptr, false, &locale, pair);
    };
    typePair();
    assert(state.isContinuousSuggestionPossible());
    assert(state.getPointToKeyLength(0, 'e') == 185.f / 255);
    assert(state.getPointToKeyLength(1, 'o') == 29.f / 255);
    pair[1] = 'z' | (17 << 21);
    typePair();
    assert(!state.isContinuousSuggestionPossible());
    assert(state.getPointToKeyLength(0, 'z') == 17.f / 255);
    assert(state.getProximityType(0, 'e', true) == SUBSTITUTION_CHAR);
    type(row);
    type(row);
    assert(state.isContinuousSuggestionPossible());
    ++row[stride - 1];
    type(row);
    assert(!state.isContinuousSuggestionPossible());
    row[1] = U'å' | (185 << 21);
    type(row);
    // 'a' and U+00E1 have the same low six bits. A filter hit alone is insufficient.
    assert(state.getProximityType(0, 'e', true) == SUBSTITUTION_CHAR);
    assert(state.getPointToKeyLength(0, 'a') == 185.f / 255);
    assert(state.getPointToKeyLength(0, U'á') != 185.f / 255);
    row[1] = U'я' | (33 << 21);
    type(row);
    assert(state.getProximityType(0, U'Я', true) == PROXIMITY_CHAR);
    assert(state.getPointToKeyLength(0, U'я') == 33.f / 255);
    type(nullptr);
    assert(state.getProximityType(0, U'Я', true) == SUBSTITUTION_CHAR);

    std::mt19937 rng(861257);
    constexpr int capacity = 5 + MAX_WORD_LENGTH * stride;
    int options[capacity] = {};
    for (int step = 0; step < 500000; ++step) {
        const int size = static_cast<int>(rng() % (MAX_WORD_LENGTH + 5)) - 2;
        const int length = rng() % (capacity + 1);
        options[0] = rng() % 2;
        SuggestOptions input(options, length);
        const bool valid = length >= 5 && !options[0] && size >= 1 && size <= MAX_WORD_LENGTH
                && length >= 5 + size * stride;
        assert((input.getDirections(size) != nullptr) == valid);
        assert(input.getDirections(INT_MAX) == nullptr && input.getDirections(INT_MIN) == nullptr);
        row[0] = step % 8 ? 'h' | (1 << 30) | ((step & 1) << 21) : static_cast<int>(rng());
        for (int i = 1; i < stride; ++i) {
            // An early terminator would hide the slot under test.
            row[i] = static_cast<int>(rng());
            if (!row[i]) row[i] = INT_MIN;
        }
        const int slot = 1 + rng() % (stride - 2);
        const int cost = rng() % 186;
        row[slot] = 'z' | (cost << 21);
        type(row);
        if (step % 8) {
            assert(state.getProximityType(0, 'z', true) == PROXIMITY_CHAR);
            assert(state.getPointToKeyLength(0, 'z') <= cost / 255.f);
        }
        if (!(step % 127)) type(nullptr);
    }
}
