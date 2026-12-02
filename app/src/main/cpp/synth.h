// Small polyphonic subtractive synth: 2 oscillators + sub + noise, resonant SVF filter,
// filter and amp ADSR, LFO (pitch / filter / tremolo).
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

constexpr int kSynthStride = 40;  // floats per layer in the parameter array

class SynthLayer {
public:
    void init(const float* p, int sr, int voiceCount) {
        sr_ = sr;
        std::memcpy(par_, p, sizeof(float) * kSynthStride);
        voices_.assign((size_t)std::max(1, voiceCount), Voice());
        update();
    }

    void noteOn(int key, float vel) {
        Voice* v = nullptr;
        for (auto& x : voices_) if (!x.active) { v = &x; break; }
        if (!v) {
            uint32_t oldest = 0xFFFFFFFFu;
            for (auto& x : voices_) if (x.aStage == 3 && x.age < oldest) { oldest = x.age; v = &x; }
            if (!v) {
                oldest = 0xFFFFFFFFu;
                for (auto& x : voices_) if (x.age < oldest) { oldest = x.age; v = &x; }
            }
        }
        if (!v) return;
        bool fresh = !v->active;
        v->active = true;
        v->gate = true;
        v->sustained = false;
        v->key = key;
        v->vel = vel;
        v->age = ++counter_;
        v->aStage = 0;
        v->fStage = 0;
        if (fresh) {
            v->aLevel = 0.f; v->fLevel = 0.f;
            v->ic1 = v->ic2 = 0.f;
            v->ph1 = v->ph2 = v->phs = 0.f;
        }
    }

    void noteOff(int key) {
        for (auto& v : voices_) {
            if (v.active && v.gate && v.key == key) {
                if (sustainOn_) v.sustained = true; else release(v);
            }
        }
    }

    void releaseAll() {
        sustainOn_ = false;
        for (auto& v : voices_) if (v.active && v.gate) release(v);
    }

    void killAll() {
        sustainOn_ = false;
        for (auto& v : voices_) { v.active = false; v.gate = false; v.aLevel = 0.f; v.aStage = 4; }
    }

    void setPitchBend(int v14) { bend_ = ((float)v14 - 8192.f) / 8192.f * 2.f; }

    void controlChange(int cc, int val) {
        if (cc == 1) modWheel_ = (float)val / 127.f;
        else if (cc == 64) {
            if (val >= 64) sustainOn_ = true;
            else {
                sustainOn_ = false;
                for (auto& v : voices_) if (v.active && v.sustained) { v.sustained = false; release(v); }
            }
        }
        else if (cc == 123) releaseAll();
        else if (cc == 120) killAll();
    }

    int activeVoices() const {
        int c = 0;
        for (auto& v : voices_) if (v.active) c++;
        return c;
    }

    void render(float* out, int n) {
        std::memset(out, 0, sizeof(float) * 2 * (size_t)n);
        for (int base = 0; base < n; base += kSub) {
            int m = std::min(kSub, n - base);
            float lfo = lfoValue(lfoPhase_);
            lfoPhase_ += lfoInc_ * (float)m;
            if (lfoPhase_ >= 1.f) lfoPhase_ -= 1.f;
            for (auto& v : voices_) if (v.active) renderVoice(v, out + base * 2, m, lfo);
        }
    }

private:
    static constexpr int kSub = 16;

    struct Voice {
        bool active = false, gate = false, sustained = false;
        int key = 0;
        float vel = 0.f;
        uint32_t age = 0;
        float ph1 = 0.f, ph2 = 0.f, phs = 0.f;
        int aStage = 4;
        float aLevel = 0.f;
        int fStage = 4;
        float fLevel = 0.f;
        float ic1 = 0.f, ic2 = 0.f;
        uint32_t rng = 22222u;
    };

    // parameter indices
    enum {
        P_WAVE1 = 0, P_OCT1, P_WAVE2, P_OCT2, P_DETUNE2, P_MIX2, P_SUB, P_NOISE, P_PW,
        P_FTYPE, P_CUTOFF, P_RES, P_ENVAMT, P_KEYTRK,
        P_FA, P_FD, P_FS, P_FR,
        P_AA, P_AD, P_AS, P_AR,
        P_LWAVE, P_LRATE, P_LPITCH, P_LFILT, P_LAMP,
        P_AVEL, P_FVEL
    };

    void update() {
        const float sr = (float)sr_;
        auto t = [](float x) { return std::max(0.001f, x); };
        aInc_ = 1.f / (t(par_[P_AA]) * sr);
        aDec_ = std::exp(-4.6f / (t(par_[P_AD]) * sr));
        aRel_ = std::exp(-4.6f / (t(par_[P_AR]) * sr));
        fInc_ = 1.f / (t(par_[P_FA]) * sr);
        fDec_ = std::exp(-4.6f / (t(par_[P_FD]) * sr));
        fRel_ = std::exp(-4.6f / (t(par_[P_FR]) * sr));
        aSus_ = std::max(0.f, std::min(1.f, par_[P_AS]));
        fSus_ = std::max(0.f, std::min(1.f, par_[P_FS]));
        lfoInc_ = std::max(0.01f, par_[P_LRATE]) / sr;
        pw_ = std::max(0.05f, std::min(0.95f, par_[P_PW] > 0.f ? par_[P_PW] : 0.5f));
    }

    static void stepEnv(int& stage, float& level, float inc, float dec, float sus, float rel) {
        switch (stage) {
            case 0: level += inc; if (level >= 1.f) { level = 1.f; stage = 1; } break;
            case 1: level = sus + (level - sus) * dec;
                    if (std::fabs(level - sus) < 0.0005f) { level = sus; stage = 2; } break;
            case 2: level = sus; break;
            case 3: level *= rel; if (level < 0.0003f) { level = 0.f; stage = 4; } break;
            default: break;
        }
    }

    void release(Voice& v) {
        v.gate = false;
        v.sustained = false;
        if (v.aStage < 3) v.aStage = 3;
        if (v.fStage < 3) v.fStage = 3;
    }

    static float polyblep(float t, float dt) {
        if (t < dt) { t /= dt; return t + t - t * t - 1.f; }
        if (t > 1.f - dt) { t = (t - 1.f) / dt; return t * t + t + t + 1.f; }
        return 0.f;
    }

    float osc(int wave, float ph, float dt) const {
        switch (wave) {
            case 0: return std::sin(6.2831853f * ph);
            case 1: return ph < 0.5f ? 4.f * ph - 1.f : 3.f - 4.f * ph;
            case 2: return 2.f * ph - 1.f - polyblep(ph, dt);
            default: {
                float v = ph < pw_ ? 1.f : -1.f;
                v += polyblep(ph, dt);
                float t2 = ph - pw_;
                if (t2 < 0.f) t2 += 1.f;
                v -= polyblep(t2, dt);
                return v;
            }
        }
    }

    float lfoValue(float ph) const {
        switch ((int)par_[P_LWAVE]) {
            case 1: return ph < 0.5f ? 4.f * ph - 1.f : 3.f - 4.f * ph;
            case 2: return 2.f * ph - 1.f;
            case 3: return ph < 0.5f ? 1.f : -1.f;
            default: return std::sin(6.2831853f * ph);
        }
    }

    void renderVoice(Voice& v, float* out, int m, float lfo) {
        const float sr = (float)sr_;
        const float lfoPitch = par_[P_LPITCH] + modWheel_ * 60.f;  // cents
        const float semis = (float)v.key + bend_ + lfo * lfoPitch / 100.f;
        const float f1 = 440.f * std::exp2((semis + par_[P_OCT1] * 12.f - 69.f) / 12.f);
        const float f2 = 440.f * std::exp2((semis + par_[P_OCT2] * 12.f + par_[P_DETUNE2] / 100.f - 69.f) / 12.f);
        const float dt1 = std::min(0.45f, f1 / sr);
        const float dt2 = std::min(0.45f, f2 / sr);
        const float dts = dt1 * 0.5f;
        const int w1 = (int)par_[P_WAVE1], w2 = (int)par_[P_WAVE2];
        const float mix2 = par_[P_MIX2], sub = par_[P_SUB], noise = par_[P_NOISE];
        const float norm = 0.28f / (1.f + mix2 + sub + noise);

        float oct = par_[P_ENVAMT] * 5.f * v.fLevel + par_[P_LFILT] * lfo +
                    par_[P_KEYTRK] * ((float)v.key - 60.f) / 12.f + par_[P_FVEL] * (v.vel - 0.7f) * 3.f;
        float fc = par_[P_CUTOFF] * std::exp2(oct);
        fc = std::max(20.f, std::min(std::min(20000.f, 0.45f * sr), fc));
        const float g = std::tan(3.14159265f * fc / sr);
        const float k = 1.f / (0.7f + std::max(0.f, std::min(1.f, par_[P_RES])) * 9.f);
        const float a1 = 1.f / (1.f + g * (g + k));
        const float a2 = g * a1;
        const float a3 = g * a2;
        const int ftype = (int)par_[P_FTYPE];
        const float velAmp = 1.f - par_[P_AVEL] + par_[P_AVEL] * v.vel;
        const float trem = 1.f - par_[P_LAMP] * (0.5f - 0.5f * lfo);

        for (int i = 0; i < m; i++) {
            stepEnv(v.aStage, v.aLevel, aInc_, aDec_, aSus_, aRel_);
            stepEnv(v.fStage, v.fLevel, fInc_, fDec_, fSus_, fRel_);
            if (v.aStage == 4) { v.active = false; break; }

            float o = osc(w1, v.ph1, dt1) + mix2 * osc(w2, v.ph2, dt2) + sub * std::sin(6.2831853f * v.phs);
            if (noise > 0.f) {
                v.rng ^= v.rng << 13; v.rng ^= v.rng >> 17; v.rng ^= v.rng << 5;
                o += noise * ((float)(int32_t)v.rng * (1.f / 2147483648.f));
            }
            o *= norm;

            float v3 = o - v.ic2;
            float v1 = a1 * v.ic1 + a2 * v3;
            float v2 = v.ic2 + a2 * v.ic1 + a3 * v3;
            v.ic1 = 2.f * v1 - v.ic1;
            v.ic2 = 2.f * v2 - v.ic2;
            if (std::fabs(v.ic1) < 1e-15f) v.ic1 = 0.f;
            if (std::fabs(v.ic2) < 1e-15f) v.ic2 = 0.f;
            float y = ftype == 0 ? v2 : (ftype == 1 ? (o - k * v1 - v2) : v1);

            float s = y * v.aLevel * velAmp * trem;
            out[2 * i] += s;
            out[2 * i + 1] += s;

            v.ph1 += dt1; if (v.ph1 >= 1.f) v.ph1 -= 1.f;
            v.ph2 += dt2; if (v.ph2 >= 1.f) v.ph2 -= 1.f;
            v.phs += dts; if (v.phs >= 1.f) v.phs -= 1.f;
        }
    }

    int sr_ = 48000;
    float par_[kSynthStride] = {0};
    std::vector<Voice> voices_;
    uint32_t counter_ = 0;
    bool sustainOn_ = false;
    float bend_ = 0.f, modWheel_ = 0.f;
    float lfoPhase_ = 0.f, lfoInc_ = 0.001f;
    float aInc_ = 0.f, aDec_ = 0.f, aRel_ = 0.f, aSus_ = 1.f;
    float fInc_ = 0.f, fDec_ = 0.f, fRel_ = 0.f, fSus_ = 1.f;
    float pw_ = 0.5f;
};
