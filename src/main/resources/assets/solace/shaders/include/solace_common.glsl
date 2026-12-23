// Shared GLSL helpers for Solace chunk and shadow shaders

const uint SOLACE_MAT_WAVING_LEAVES = 8u;
const uint SOLACE_MAT_WAVING_PLANT  = 16u;
const uint SOLACE_MAT_EMISSIVE      = 32u;
const uint SOLACE_MAT_PLANT_TOP     = 64u;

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
        float phase = worldMod.x * 0.65 + worldMod.y * 0.45 + worldMod.z * 0.55;
        float dx = sin(t * 1.10 + phase) * 0.032 + sin(t * 2.30 + phase * 1.70) * 0.012;
        float dy = cos(t * 0.90 + phase * 1.30) * 0.018;
        float dz = cos(t * 1.00 + phase * 0.80) * 0.028 + sin(t * 2.10 + phase * 1.50) * 0.010;
        return position + vec3(dx, dy, dz) * windScale;
    }

    float localY = fract(worldMod.y);
    float heightWeight = isPlantTop ? (1.0 + localY * 0.60) : (localY * localY);
    float phase = worldMod.x * 0.80 + worldMod.z * 0.70;
    float gust = 0.70 + 0.30 * sin(t * 0.35 + worldMod.x * 0.12 + worldMod.z * 0.10);
    float dx = (sin(t * 1.70 + phase) * 0.055 + sin(t * 3.10 + phase * 1.40) * 0.018) * gust;
    float dz = (cos(t * 1.45 + phase * 0.90) * 0.042 + cos(t * 2.70 + phase * 1.60) * 0.014) * gust;
    return position + vec3(dx, 0.0, dz) * heightWeight * windScale;
}

vec3 solaceAcesFilmic(vec3 x) {
    // Narkowicz 2015 ACES Filmic curve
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
