// Lightweight stereo effects: chorus, ping-pong delay, Freeverb-style reverb.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>
#include <vector>

constexpr int kFxChunk = 256;  // max frames per process call

struct FxParams {
    float chorusRate = 0.8f;      // Hz
    float chorusDepthMs = 3.0f;
    float delayTimeMs = 380.f;
    float delayFeedback = 0.35f;
    float delayDamp = 0.4f;       // 0..1, higher = darker repeats
    float reverbSize = 0.6f;      // 0..1
    float reverbDamp = 0.5f;      // 0..1
    float returnLevel = 1.0f;
};

inline float fxDenorm(float x) { return std::fabs(x) < 1e-15f ? 0.f : x; }

class Chorus {
public:
    void init(int sr) {
        sr_ = sr;
        buf_.assign((size_t)(sr * 0.06f) + 16, 0.f);
        w_ = 0;
        phase_ = 0.f;
    }
    void process(const float* in, float* out, int n, float rate, float depthMs, float ret) {
        if (buf_.empty()) return;
        const int size = (int)buf_.size();
        const float baseMs = 11.f;
        const float inc = rate / (float)sr_;
        for (int i = 0; i < n; i++) {
            buf_[w_] = (in[2 * i] + in[2 * i + 1]) * 0.5f;
            float la = std::sin(6.2831853f * phase_);
            float lb = std::sin(6.2831853f * (phase_ + 0.25f));
            float da = (baseMs + depthMs * la) * (float)sr_ * 0.001f;
            float db = (baseMs + depthMs * lb) * (float)sr_ * 0.001f;
            out[2 * i] += tap(da, size) * ret;
            out[2 * i + 1] += tap(db, size) * ret;
            if (++w_ >= size) w_ = 0;
            phase_ += inc;
            if (phase_ >= 1.f) phase_ -= 1.f;
        }
    }
private:
    float tap(float delay, int size) const {
        float rp = (float)w_ - delay;
        while (rp < 0.f) rp += (float)size;
        int i0 = (int)rp;
        float fr = rp - (float)i0;
        int i1 = i0 + 1;
        if (i0 >= size) i0 -= size;
        if (i1 >= size) i1 -= size;
        return buf_[i0] + (buf_[i1] - buf_[i0]) * fr;
    }
    std::vector<float> buf_;
    int sr_ = 48000, w_ = 0;
    float phase_ = 0.f;
};

class PingPongDelay {
public:
    void init(int sr) {
        sr_ = sr;
        len_ = (int)(sr * 1.05f) + 8;
        l_.assign((size_t)len_, 0.f);
        r_.assign((size_t)len_, 0.f);
        w_ = 0;
        lpL_ = lpR_ = 0.f;
    }
    void process(const float* in, float* out, int n, float timeMs, float fb, float damp, float ret) {
        if (l_.empty()) return;
        int d = (int)(timeMs * (float)sr_ * 0.001f);
        d = std::max(1, std::min(len_ - 1, d));
        float a = 1.f - std::max(0.f, std::min(1.f, damp)) * 0.85f;
        fb = std::max(0.f, std::min(0.95f, fb));
        for (int i = 0; i < n; i++) {
            int rp = w_ - d;
            if (rp < 0) rp += len_;
            float dl = l_[rp], dr = r_[rp];
            lpL_ += a * (dl - lpL_);
            lpR_ += a * (dr - lpR_);
            lpL_ = fxDenorm(lpL_);
            lpR_ = fxDenorm(lpR_);
            float m = (in[2 * i] + in[2 * i + 1]) * 0.5f;
            l_[w_] = m + lpR_ * fb;
            r_[w_] = lpL_ * fb;
            out[2 * i] += dl * ret;
            out[2 * i + 1] += dr * ret;
            if (++w_ >= len_) w_ = 0;
        }
    }
private:
    std::vector<float> l_, r_;
    int sr_ = 48000, len_ = 0, w_ = 0;
    float lpL_ = 0.f, lpR_ = 0.f;
};

class Reverb {
public:
    void init(int sr) {
        static const int combT[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        static const int apT[4] = {556, 441, 341, 225};
        const float k = (float)sr / 44100.f;
        for (int c = 0; c < 8; c++) {
            combL_[c].init(std::max(8, (int)(combT[c] * k)));
            combR_[c].init(std::max(8, (int)((combT[c] + 23) * k)));
        }
        for (int a = 0; a < 4; a++) {
            apL_[a].init(std::max(8, (int)(apT[a] * k)));
            apR_[a].init(std::max(8, (int)((apT[a] + 23) * k)));
        }
    }
    void process(const float* in, float* out, int n, float size, float damp, float ret) {
        float fb = 0.7f + std::max(0.f, std::min(1.f, size)) * 0.28f;
        float dm = std::max(0.f, std::min(1.f, damp)) * 0.4f;
        for (int i = 0; i < n; i++) {
            float x = (in[2 * i] + in[2 * i + 1]) * 0.015f;
            float oL = 0.f, oR = 0.f;
            for (int c = 0; c < 8; c++) {
                oL += combL_[c].process(x, fb, dm);
                oR += combR_[c].process(x, fb, dm);
            }
            for (int a = 0; a < 4; a++) {
                oL = apL_[a].process(oL);
                oR = apR_[a].process(oR);
            }
            out[2 * i] += oL * 3.f * ret;
            out[2 * i + 1] += oR * 3.f * ret;
        }
    }
private:
    struct Comb {
        std::vector<float> b;
        int idx = 0;
        float filt = 0.f;
        void init(int n) { b.assign((size_t)n, 0.f); idx = 0; filt = 0.f; }
        float process(float in, float fb, float damp) {
            float o = b[idx];
            filt = fxDenorm(o * (1.f - damp) + filt * damp);
            b[idx] = in + filt * fb;
            if (++idx >= (int)b.size()) idx = 0;
            return o;
        }
    };
    struct Allpass {
        std::vector<float> b;
        int idx = 0;
        void init(int n) { b.assign((size_t)n, 0.f); idx = 0; }
        float process(float in) {
            float bo = b[idx];
            float o = -in + bo;
            b[idx] = fxDenorm(in + bo * 0.5f);
            if (++idx >= (int)b.size()) idx = 0;
            return o;
        }
    };
    Comb combL_[8], combR_[8];
    Allpass apL_[4], apR_[4];
};

// One chain per patch: layers feed it through per-layer send levels.
class FxChain {
public:
    FxParams p;
    bool useC = false, useD = false, useR = false;
    float busC[kFxChunk * 2], busD[kFxChunk * 2], busR[kFxChunk * 2];

    void init(int sr, const FxParams& params, bool c, bool d, bool r) {
        p = params;
        useC = c; useD = d; useR = r;
        if (c) chorus_.init(sr);
        if (d) delay_.init(sr);
        if (r) reverb_.init(sr);
    }
    void clear(int n) {
        size_t bytes = sizeof(float) * 2 * (size_t)n;
        if (useC) std::memset(busC, 0, bytes);
        if (useD) std::memset(busD, 0, bytes);
        if (useR) std::memset(busR, 0, bytes);
    }
    void process(float* out, int n) {
        if (useC) chorus_.process(busC, out, n, p.chorusRate, p.chorusDepthMs, p.returnLevel);
        if (useD) delay_.process(busD, out, n, p.delayTimeMs, p.delayFeedback, p.delayDamp, p.returnLevel);
        if (useR) reverb_.process(busR, out, n, p.reverbSize, p.reverbDamp, p.returnLevel);
    }
    bool any() const { return useC || useD || useR; }
private:
    Chorus chorus_;
    PingPongDelay delay_;
    Reverb reverb_;
};
