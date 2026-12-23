#version 330 core

in vec2 v_Uv;

uniform sampler2D u_SceneTex;
uniform sampler2D u_BloomHalfTex;
uniform sampler2D u_BloomQuarterTex;
uniform sampler2D u_GodraysTex;

uniform vec2 u_InvResolution;
uniform int u_BloomEnabled;
uniform float u_BloomStrength;
uniform int u_GodraysEnabled;
uniform int u_FxaaEnabled;

out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 applyFxaa(vec2 uv) {
    vec3 rgbM  = texture(u_SceneTex, uv).rgb;
    vec3 rgbNW = texture(u_SceneTex, uv + vec2(-1.0, -1.0) * u_InvResolution).rgb;
    vec3 rgbNE = texture(u_SceneTex, uv + vec2( 1.0, -1.0) * u_InvResolution).rgb;
    vec3 rgbSW = texture(u_SceneTex, uv + vec2(-1.0,  1.0) * u_InvResolution).rgb;
    vec3 rgbSE = texture(u_SceneTex, uv + vec2( 1.0,  1.0) * u_InvResolution).rgb;

    float lumaM  = luma(rgbM);
    float lumaNW = luma(rgbNW);
    float lumaNE = luma(rgbNE);
    float lumaSW = luma(rgbSW);
    float lumaSE = luma(rgbSE);

    float lumaMin = min(lumaM, min(min(lumaNW, lumaNE), min(lumaSW, lumaSE)));
    float lumaMax = max(lumaM, max(max(lumaNW, lumaNE), max(lumaSW, lumaSE)));
    float range = lumaMax - lumaMin;

    if (range < max(0.0312, lumaMax * 0.125)) {
        return rgbM;
    }

    vec2 dir;
    dir.x = -((lumaNW + lumaNE) - (lumaSW + lumaSE));
    dir.y =  ((lumaNW + lumaSW) - (lumaNE + lumaSE));

    float dirReduce = max((lumaNW + lumaNE + lumaSW + lumaSE) * 0.03125, 1.0 / 128.0);
    float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
    dir = clamp(dir * rcpDirMin, vec2(-8.0), vec2(8.0)) * u_InvResolution;

    vec3 rgbA = 0.5 * (
        texture(u_SceneTex, uv + dir * (1.0 / 3.0 - 0.5)).rgb +
        texture(u_SceneTex, uv + dir * (2.0 / 3.0 - 0.5)).rgb
    );
    vec3 rgbB = rgbA * 0.5 + 0.25 * (
        texture(u_SceneTex, uv + dir * -0.5).rgb +
        texture(u_SceneTex, uv + dir *  0.5).rgb
    );
    float lumaB = luma(rgbB);

    return (lumaB < lumaMin || lumaB > lumaMax) ? rgbA : rgbB;
}

void main() {
    vec3 outCol = (u_FxaaEnabled != 0) ? applyFxaa(v_Uv) : texture(u_SceneTex, v_Uv).rgb;
    if (u_BloomEnabled != 0 && u_BloomStrength > 0.001) {
        vec3 b1 = texture(u_BloomHalfTex, v_Uv).rgb;
        vec3 b2 = texture(u_BloomQuarterTex, v_Uv).rgb;
        outCol += (b1 * 0.45 + b2 * 0.65) * u_BloomStrength;
    }
    if (u_GodraysEnabled != 0) {
        outCol += texture(u_GodraysTex, v_Uv).rgb;
    }
    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
