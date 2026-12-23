// Shared GLSL helpers for Solace chunk, shadow, sky, and water shaders

const uint SOLACE_MAT_WAVING_LEAVES = 8u;
const uint SOLACE_MAT_WAVING_PLANT  = 16u;
const uint SOLACE_MAT_EMISSIVE      = 32u;
const uint SOLACE_MAT_PLANT_TOP     = 64u;
const uint SOLACE_MAT_WATER         = 128u;
const uint SOLACE_MAT_WATER_TOP     = SOLACE_MAT_WATER | SOLACE_MAT_PLANT_TOP;

// Exact integer harmonic base frequency for the 64-block cameraMod wrap (2*PI / 64.0).
const float SOLACE_WRAP_FREQ = 0.0981747704;

vec3 solaceSafeNormalize(vec3 v) {
    float len2 = dot(v, v);
    return (len2 > 1e-8) ? v * inversesqrt(len2) : vec3(0.0, 1.0, 0.0);
}

vec3 solaceApplyWaving(vec3 position, vec3 cameraMod, uint materialParams, float time, float rainStrength, float waveStrength) {
    if (waveStrength <= 0.001) {
        return position;
    }

    bool isLeaves = (materialParams & SOLACE_MAT_WAVING_LEAVES) != 0u;
    bool isPlant = (materialParams & SOLACE_MAT_WAVING_PLANT) != 0u;
    if (!isLeaves && !isPlant) {
        return position;
    }

    bool isPlantTop = (materialParams & SOLACE_MAT_PLANT_TOP) != 0u;
    vec3 worldMod = position + cameraMod;
    float windScale = waveStrength * (1.0 + rainStrength * 0.55);
    float t = time * (1.35 + rainStrength * 0.60);

    if (isLeaves) {
        // Integer multiples of SOLACE_WRAP_FREQ and integer harmonics of phase eliminate 64-block wrap snaps.
        float phase = (worldMod.x * 7.0 + worldMod.y * 5.0 + worldMod.z * 6.0) * SOLACE_WRAP_FREQ;
        float dx = sin(t * 1.10 + phase) * 0.032 + sin(t * 2.30 + phase * 2.0) * 0.012;
        float dy = cos(t * 0.90 + phase) * 0.018;
        float dz = cos(t * 1.00 + phase) * 0.028 + sin(t * 2.10 + phase * 2.0) * 0.010;
        return position + vec3(dx, dy, dz) * windScale;
    }

    float localY = fract(worldMod.y);
    float heightWeight = isPlantTop ? (1.0 + localY * 0.60) : (localY * localY);
    float phase = (worldMod.x * 8.0 + worldMod.z * 7.0) * SOLACE_WRAP_FREQ;
    float gust = 0.70 + 0.30 * sin(t * 0.35 + (worldMod.x + worldMod.z) * SOLACE_WRAP_FREQ);
    float dx = (sin(t * 1.70 + phase) * 0.055 + sin(t * 3.10 + phase * 2.0) * 0.018) * gust;
    float dz = (cos(t * 1.45 + phase) * 0.042 + cos(t * 2.70 + phase * 2.0) * 0.014) * gust;
    return position + vec3(dx, 0.0, dz) * heightWeight * windScale;
}

vec3 solaceApplyWaterWave(vec3 position, vec3 cameraMod, uint materialParams, float time, float waveStrength, int dimension) {
    if (dimension != 0 || waveStrength <= 0.001 || (materialParams & SOLACE_MAT_WATER_TOP) != SOLACE_MAT_WATER_TOP) {
        return position;
    }
    float distFade = 1.0 - smoothstep(36.0, 96.0, length(position));
    if (distFade <= 0.001) {
        return position;
    }
    vec3 worldMod = position + cameraMod;
    float localY = fract(worldMod.y);
    // Dampen near exact block-bottom/top Y boundaries so flowing lips and waterlogged tops do not clip/crack.
    float borderDamp = smoothstep(0.0, 0.15, localY) * (1.0 - smoothstep(0.95, 1.0, localY));
    float w = sin(worldMod.x * (12.0 * SOLACE_WRAP_FREQ) + time * 1.60) * cos(worldMod.z * (10.0 * SOLACE_WRAP_FREQ) + time * 1.25) * 0.028;
    w += sin((worldMod.x * 22.0 - worldMod.z * 19.0) * SOLACE_WRAP_FREQ + time * 2.40) * 0.014;
    return position + vec3(0.0, w * waveStrength * borderDamp * distFade, 0.0);
}

vec3 solaceAcesFilmic(vec3 x) {
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

vec3 solaceApplySaturation(vec3 color, float saturation) {
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    return clamp(mix(vec3(luma), color, saturation), 0.0, 1.0);
}

float solaceHash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float solaceValueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);

    float a = solaceHash21(i);
    float b = solaceHash21(i + vec2(1.0, 0.0));
    float c = solaceHash21(i + vec2(0.0, 1.0));
    float d = solaceHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float solacePeriodicValueNoise(vec2 p, float period) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);

    vec2 i0 = mod(i, period);
    vec2 i1 = mod(i + 1.0, period);

    float a = solaceHash21(i0);
    float b = solaceHash21(vec2(i1.x, i0.y));
    float c = solaceHash21(vec2(i0.x, i1.y));
    float d = solaceHash21(i1);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// Returns vec3(noiseValue, dNoise/dp.x, dNoise/dp.y), periodic with exact integer period.
vec3 solacePeriodicValueNoiseDeriv(vec2 p, float period) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 du = 6.0 * f * (1.0 - f);

    vec2 i0 = mod(i, period);
    vec2 i1 = mod(i + 1.0, period);

    float a = solaceHash21(i0);
    float b = solaceHash21(vec2(i1.x, i0.y));
    float c = solaceHash21(vec2(i0.x, i1.y));
    float d = solaceHash21(i1);

    float val = mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
    float dvdx = mix(b - a, d - c, u.y) * du.x;
    float dvdy = mix(c - a, d - b, u.x) * du.y;
    return vec3(val, dvdx, dvdy);
}

float solaceFbm3(vec2 p) {
    float v = 0.0;
    float amp = 0.55;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 3; i++) {
        v += amp * solaceValueNoise(p);
        p = rot * p * 2.07 + vec2(13.1, 7.7);
        amp *= 0.48;
    }
    return v;
}

vec3 solaceWaterNormal(vec2 xz, float time, float strength, float fragDist, float pixelFootprint) {
    // Frequencies 0.75, 1.75, 3.50 are exact dyadic rationals whose products with 64.0 are integers (48, 112, 224).
    // Fade each octave smoothly before its Nyquist limit to eliminate distant moire/rainbow aliasing.
    float w0 = (1.0 - smoothstep(0.32, 0.90, pixelFootprint)) * (1.0 - smoothstep(52.0, 140.0, fragDist));
    float w1 = (1.0 - smoothstep(0.14, 0.40, pixelFootprint)) * (1.0 - smoothstep(24.0, 72.0, fragDist));
    float w2 = (1.0 - smoothstep(0.07, 0.20, pixelFootprint)) * (1.0 - smoothstep(14.0, 40.0, fragDist));

    vec2 grad = vec2(0.0);
    if (w0 > 0.001) {
        vec3 n0 = solacePeriodicValueNoiseDeriv(xz * 0.75 + vec2(time * 0.42, time * 0.25), 48.0);
        grad += n0.yz * (0.55 * 0.75 * w0);
    }
    if (w1 > 0.001) {
        vec3 n1 = solacePeriodicValueNoiseDeriv(xz * 1.75 + vec2(-time * 0.58, time * 0.48), 112.0);
        grad += n1.yz * (0.30 * 1.75 * w1);
    }
    if (w2 > 0.001) {
        vec3 n2 = solacePeriodicValueNoiseDeriv(xz * 3.50 + vec2(time * 0.90, -time * 0.72), 224.0);
        grad += n2.yz * (0.15 * 3.50 * w2);
    }

    float scale = 0.45 * strength;
    return solaceSafeNormalize(vec3(-grad.x * scale, 1.0, -grad.y * scale));
}

// Unified procedural sky used by sky dome, water Fresnel reflections, and horizon fog.
vec3 solaceEvaluateSky(
    vec3 dir,
    vec3 sunDir,
    float dayFactor,
    float rainStrength,
    float time,
    int cloudsEnabled,
    int dimension,
    bool includeDiscs
) {
    vec3 d = solaceSafeNormalize(dir);

    if (dimension == 1) {
        // NETHER: smoky crimson-amber atmospheric gradient
        vec3 horizon = vec3(0.42, 0.13, 0.07);
        vec3 zenith = vec3(0.14, 0.04, 0.03);
        vec3 nadir = vec3(0.24, 0.07, 0.04);
        vec3 col = d.y >= 0.0 ? mix(horizon, zenith, smoothstep(0.0, 0.75, d.y)) : mix(horizon, nadir, smoothstep(0.0, 0.6, -d.y));
        float haze = solaceFbm3(d.xz / (abs(d.y) + 0.45) * 1.4 + vec2(time * 0.015, -time * 0.01));
        col += vec3(0.20, 0.06, 0.02) * haze * (1.0 - abs(d.y) * 0.7);
        return col;
    }

    if (dimension == 2) {
        // END: deep cosmic indigo gradient with subtle violet horizon glow
        float h = clamp(d.y, -1.0, 1.0);
        vec3 horizon = vec3(0.16, 0.10, 0.24);
        vec3 zenith = vec3(0.03, 0.02, 0.07);
        vec3 col = mix(horizon, zenith, smoothstep(0.0, 0.70, abs(h)));
        float nebula = solaceFbm3(d.xz / (abs(d.y) + 0.5) * 2.0 + vec2(time * 0.008, 0.0));
        col += vec3(0.11, 0.06, 0.18) * nebula * 0.65;
        if (d.y > 0.0) {
            float starFade = smoothstep(0.0, 0.22, d.y);
            vec2 starCell = floor(d.xz / (d.y + 0.25) * 42.0);
            float s = solaceHash21(starCell);
            if (s > 0.992) {
                col += vec3(0.82, 0.74, 1.0) * smoothstep(0.992, 0.999, s) * 0.8 * starFade;
            }
        }
        return col;
    }

    // OVERWORLD
    vec3 moonDir = -sunDir;
    float sunElev = sunDir.y;
    float golden = 1.0 - smoothstep(-0.02, 0.40, max(0.0, sunElev));
    golden *= smoothstep(-0.22, 0.04, sunElev);

    vec3 dayZenith = vec3(0.17, 0.40, 0.86);
    vec3 dayHorizon = vec3(0.62, 0.78, 0.96);
    vec3 nightZenith = vec3(0.025, 0.04, 0.10);
    vec3 nightHorizon = vec3(0.08, 0.11, 0.20);
    vec3 rainZenith = vec3(0.24, 0.28, 0.34);
    vec3 rainHorizon = vec3(0.42, 0.46, 0.52);

    vec3 zenith = mix(nightZenith, dayZenith, dayFactor);
    vec3 horizon = mix(nightHorizon, dayHorizon, dayFactor);

    vec3 sunsetTint = vec3(1.00, 0.48, 0.22);
    float cosSunClamped = max(dot(d, sunDir), 0.0);
    float cosSun2 = cosSunClamped * cosSunClamped;
    float cosSun4 = cosSun2 * cosSun2;
    float sunAzimuthGlow = cosSun4;
    horizon = mix(horizon, sunsetTint, golden * 0.72);

    zenith = mix(zenith, mix(rainZenith * 0.3, rainZenith, dayFactor), rainStrength * 0.82);
    horizon = mix(horizon, mix(rainHorizon * 0.3, rainHorizon, dayFactor), rainStrength * 0.82);

    vec3 col;
    if (d.y >= 0.0) {
        float elev = clamp(d.y, 0.0, 1.0);
        col = mix(horizon, zenith, pow(max(elev, 1e-4), 0.55));
    } else {
        // Below horizon smoothly darkens toward deep fog tone
        col = mix(horizon, horizon * 0.45, smoothstep(0.0, 0.45, -d.y));
    }

    // Warm horizon Mie scatter near the sun
    col += mix(vec3(1.0, 0.62, 0.32), vec3(1.0, 0.88, 0.72), 1.0 - golden) * sunAzimuthGlow * (0.28 + 0.52 * golden) * (1.0 - rainStrength * 0.85) * smoothstep(-0.20, 0.10, sunElev);

    // Night stars (fade out in rain and daylight)
    float starVis = (1.0 - dayFactor) * (1.0 - rainStrength * 0.92) * smoothstep(0.04, 0.28, d.y);
    if (includeDiscs && starVis > 0.01) {
        vec2 starUv = d.xz / (d.y + 0.32) * 58.0;
        vec2 cell = floor(starUv);
        float rnd = solaceHash21(cell);
        if (rnd > 0.988) {
            vec2 local = fract(starUv) - 0.5;
            float dist = length(local);
            float twinkle = 0.75 + 0.25 * sin(time * (1.5 + rnd * 2.5) + rnd * 40.0);
            float star = smoothstep(0.24, 0.02, dist) * smoothstep(0.988, 0.998, rnd) * twinkle;
            vec3 starCol = mix(vec3(0.75, 0.84, 1.0), vec3(1.0, 0.92, 0.80), fract(rnd * 17.3));
            col += starCol * star * starVis * 1.15;
        }
    }

    // Soft round procedural sun & moon discs with corona glow
    if (includeDiscs) {
        float clearSky = 1.0 - rainStrength * 0.82;
        float cosSun = dot(d, sunDir);
        float sunDisc = smoothstep(0.9984, 0.9992, cosSun) * smoothstep(-0.08, 0.04, sunElev);
        float cosSun8 = cosSun4 * cosSun4;
        float sunHalo = pow(cosSunClamped, 48.0) * 0.85 + cosSun8 * 0.18;
        vec3 sunCoreCol = mix(vec3(1.0, 0.94, 0.82), vec3(1.0, 0.65, 0.35), golden);
        col += sunCoreCol * (sunDisc * 2.2 + sunHalo * smoothstep(-0.14, 0.06, sunElev)) * clearSky;

        float cosMoon = dot(d, moonDir);
        float moonVis = smoothstep(-0.05, 0.08, moonDir.y) * (1.0 - dayFactor * 0.85);
        float moonDisc = smoothstep(0.9988, 0.99935, cosMoon);
        float moonHalo = pow(max(cosMoon, 0.0), 42.0) * 0.32;
        col += vec3(0.76, 0.86, 1.0) * (moonDisc * 1.35 + moonHalo) * moonVis * clearSky;
    }

    // Soft layered 2D FBM clouds
    if (cloudsEnabled != 0 && d.y > 0.015) {
        float cloudPlane = 1.0 / (d.y + 0.16);
        vec2 wind = vec2(time * 0.022, time * 0.009);
        vec2 cuv1 = d.xz * cloudPlane * 0.55 + wind;
        vec2 cuv2 = d.xz * cloudPlane * 1.10 + wind * 1.45;
        float n = solaceFbm3(cuv1) * 0.70 + solaceValueNoise(cuv2) * 0.30;
        float coverage = mix(0.50, 0.34, rainStrength);
        float density = smoothstep(coverage, coverage + 0.28, n);
        density *= smoothstep(0.015, 0.18, d.y); // soft horizon fade

        vec3 cloudLit = mix(vec3(0.24, 0.28, 0.42), mix(vec3(1.0, 0.98, 0.96), vec3(1.0, 0.64, 0.40), golden * 0.85), dayFactor);
        vec3 cloudShade = mix(vec3(0.11, 0.14, 0.24), mix(vec3(0.62, 0.70, 0.84), vec3(0.58, 0.40, 0.52), golden * 0.75), dayFactor);
        cloudLit = mix(cloudLit, vec3(0.46, 0.50, 0.56) * mix(0.35, 1.0, dayFactor), rainStrength * 0.80);
        cloudShade = mix(cloudShade, vec3(0.28, 0.31, 0.36) * mix(0.35, 1.0, dayFactor), rainStrength * 0.80);

        float cosSun6 = cosSun4 * cosSun2;
        float silverLining = cosSun6 * dayFactor * (1.0 - rainStrength * 0.7);
        vec3 cloudCol = mix(cloudShade, cloudLit, smoothstep(0.2, 0.85, n)) + vec3(1.0, 0.82, 0.62) * silverLining * 0.38;
        col = mix(col, cloudCol, density * mix(0.76, 0.90, rainStrength));
    }

    return col;
}
