// SPDX-FileCopyrightText: 2026 Destin Moss <https://youcoded.ai>
//
// SPDX-License-Identifier: MIT

#include "swipekb/swipe_layout.hpp"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <fstream>
#include <sstream>

namespace swipekb {

std::u32string decodeUtf8(std::string_view s) {
    std::u32string out;
    for (size_t i = 0; i < s.size();) {
        const unsigned char c = s[i];
        char32_t cp; int n;
        if (c < 0x80) { cp = c; n = 1; }
        else if ((c >> 5) == 6) { cp = c & 0x1f; n = 2; }
        else if ((c >> 4) == 14) { cp = c & 0x0f; n = 3; }
        else if ((c >> 3) == 30) { cp = c & 0x07; n = 4; }
        else { ++i; continue; }   // stray byte: skip rather than guess
        if (i + n > s.size()) break;
        bool ok = true;
        for (int k = 1; k < n; ++k) {
            const unsigned char cc = s[i + k];
            if ((cc >> 6) != 2) { ok = false; break; }
            cp = (cp << 6) | (cc & 0x3f);
        }
        if (ok) out.push_back(cp);
        i += ok ? n : 1;
    }
    return out;
}

char32_t lowerChar(char32_t c) {
    if (c < 0x80) return c >= 'A' && c <= 'Z' ? c + 32 : c;
    if (c >= 0xC0 && c <= 0xDE && c != 0xD7) return c + 32;                  // Latin-1
    if (c == 0x130) return 'i';                                              // dotted capital I
    if (c == 0x178) return 0xFF;
    if (c == 0x138 || c == 0x149 || c == 0x17F) return c;                    // lower case with no upper case partner
    if (c >= 0x100 && c <= 0x17F) {                                          // Latin Extended-A: pairs, parity flips at 0x139
        const bool pairUpperIsEven = c < 0x139 || (c >= 0x14A && c < 0x179);
        return (c & 1) == (pairUpperIsEven ? 0 : 1) ? c + 1 : c;
    }
    if (c == 0x386) return 0x3AC;
    if (c >= 0x388 && c <= 0x38A) return c + 37;
    if (c == 0x38C) return 0x3CC;
    if (c == 0x38E || c == 0x38F) return c + 63;
    if (c >= 0x391 && c <= 0x3A9 && c != 0x3A2) return c + 32;               // Greek
    if (c >= 0x410 && c <= 0x42F) return c + 32;                             // Cyrillic
    if (c >= 0x400 && c <= 0x40F) return c + 80;
    return c;
}

char32_t foldChar(char32_t c) {
    c = lowerChar(c);
    if (c < 0x80) return c;
    switch (c) {
    case 0xE0: case 0xE1: case 0xE2: case 0xE3: case 0xE4: case 0xE5: case 0xE6: return 'a';
    case 0xE7: return 'c';
    case 0xE8: case 0xE9: case 0xEA: case 0xEB: return 'e';
    case 0xEC: case 0xED: case 0xEE: case 0xEF: return 'i';
    case 0xF1: return 'n';
    case 0xF2: case 0xF3: case 0xF4: case 0xF5: case 0xF6: case 0xF8: case 0x153: return 'o';
    case 0xF9: case 0xFA: case 0xFB: case 0xFC: return 'u';
    case 0xFD: case 0xFF: return 'y';
    case 0xDF: return 's';
    case 0x3AC: return 0x3B1; case 0x3AD: return 0x3B5; case 0x3AE: return 0x3B7; case 0x3AF: case 0x3CA: case 0x390: return 0x3B9;
    case 0x3CC: return 0x3BF; case 0x3CD: case 0x3CB: case 0x3B0: return 0x3C5; case 0x3CE: return 0x3C9; case 0x3C2: return 0x3C3;
    case 0x451: return 0x435;                                                // Cyrillic yo -> ie
    case 0x622: case 0x623: case 0x625: case 0x671: return 0x627;            // Arabic hamza and madda forms -> alef
    case 0x629: return 0x647; case 0x649: case 0x626: return 0x64A;          // teh marbuta -> heh, alef maksura and hamza-yeh -> yeh
    case 0x5DA: return 0x5DB; case 0x5DD: return 0x5DE; case 0x5DF: return 0x5E0; case 0x5E3: return 0x5E4; case 0x5E5: return 0x5E6;   // Hebrew final forms
    default: break;
    }
    if (c >= 0x100 && c <= 0x17F) {
        // Latin Extended-A letters -> base letter (a, c, d, e, g, h, i, j, k, l, n, o, r, s, t, u, w, y, z).
        static const char kBase[] =
            "aaaaaaccccccccdd" "ddeeeeeeeeeegggg" "gggghhhhiiiiiiii" "iiiijjkkklllllll"
            "lllnnnnnnnnnoooo" "oooorrrrrrssssss" "sstttttt" "uuuuuuuu" "uuuuwwyyyzzzzzzs";
        static_assert(sizeof(kBase) == 0x80 + 1, "one entry per code point");
        return kBase[c - 0x100];
    }
    return c;
}

std::string lowerUtf8(std::string_view s) {
    std::string out;
    for (char32_t c : decodeUtf8(s)) {
        c = lowerChar(c);
        if (c < 0x80) out.push_back(char(c));
        else if (c < 0x800) { out.push_back(char(0xC0 | (c >> 6))); out.push_back(char(0x80 | (c & 0x3f))); }
        else if (c < 0x10000) { out.push_back(char(0xE0 | (c >> 12))); out.push_back(char(0x80 | ((c >> 6) & 0x3f))); out.push_back(char(0x80 | (c & 0x3f))); }
        else { out.push_back(char(0xF0 | (c >> 18))); out.push_back(char(0x80 | ((c >> 12) & 0x3f))); out.push_back(char(0x80 | ((c >> 6) & 0x3f))); out.push_back(char(0x80 | (c & 0x3f))); }
    }
    return out;
}

SwipeLayout::SwipeLayout(std::vector<SwipeKey> keys) : keys_(std::move(keys)) {
    // WHY the key pitch (distance between neighbouring key centres), not the key's drawn width: real boards leave
    // gaps between keys, so half the drawn width understates the spacing a finger actually travels (measured: 20%
    // on a common HeliBoard layout). Median distance to the nearest other key centre is 0.1 on a 10-key row.
    std::vector<float> nearest;
    for (size_t i = 0; i < keys_.size(); ++i) {
        float best = 1e9f;
        for (size_t j = 0; j < keys_.size(); ++j)
            if (i != j) best = std::min(best, std::hypot(keys_[i].cx - keys_[j].cx, keys_[i].cy - keys_[j].cy));
        if (best < 1e8f) nearest.push_back(best);
    }
    if (!nearest.empty()) {
        std::nth_element(nearest.begin(), nearest.begin() + nearest.size() / 2, nearest.end());
        unit_ = 1.f / std::max(1e-3f, nearest[nearest.size() / 2]);
    }
    for (size_t i = 0; i < keys_.size(); ++i) byCodepoint_.emplace(keys_[i].label, int(i));   // first key wins
}

bool SwipeLayout::loadTsv(const std::string &path) {
    std::ifstream in(path);
    if (!in) return false;
    std::string line;
    std::getline(in, line);   // header
    std::vector<SwipeKey> keys;
    while (std::getline(in, line)) {
        std::istringstream ss(line);
        std::string label; float cx, cy, hw, hh;
        if (!(std::getline(ss, label, '\t') && (ss >> cx >> cy >> hw >> hh))) continue;
        const auto cps = decodeUtf8(label);
        if (cps.size() != 1 || hw <= 0 || hh <= 0) continue;
        keys.push_back({lowerChar(cps[0]), cx, cy, hw, hh});
    }
    if (keys.empty()) return false;
    *this = SwipeLayout(std::move(keys));
    return true;
}

int SwipeLayout::keyOf(char32_t c) const {
    auto at = [&](char32_t x) { const auto it = byCodepoint_.find(x); return it == byCodepoint_.end() ? -1 : it->second; };
    // Exact label first (a layout with its own n-tilde key keeps it), then the folded base letter.
    if (int k = at(lowerChar(c)); k >= 0) return k;
    return at(foldChar(c));
}

std::vector<int> SwipeLayout::wordKeys(std::string_view utf8, int *rawLen) const {
    std::vector<int> out;
    int raw = 0;
    for (char32_t c : decodeUtf8(utf8)) {
        const int k = keyOf(c);
        if (k < 0) continue;
        ++raw;
        if (out.empty() || out.back() != k) out.push_back(k);
    }
    if (rawLen) *rawLen = raw;
    return out;
}

}
