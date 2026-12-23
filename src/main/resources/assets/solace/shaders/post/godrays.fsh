#version 330 core

in vec2 v_Uv;

uniform sampler2D u_DepthTex;
uniform vec2 u_LightScreenPos;
uniform vec3 u_RayColor;
uniform float u_Intensity;

out vec4 fragColor;

void main() {
    if (u_Intensity <= 0.001) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    float distToLight = length(v_Uv - u_LightScreenPos);
    float radialFalloff = 1.0 - smoothstep(0.15, 0.95, distToLight);
    if (radialFalloff <= 0.001) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    const int SAMPLES = 12;
    vec2 delta = (v_Uv - u_LightScreenPos) * (0.85 / float(SAMPLES));
    // Per-pixel interleaved gradient noise jitter reduces silhouette banding.
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec2 uv = v_Uv - delta * jitter;
    float illuminationDecay = 1.0;
    float accum = 0.0;

    for (int i = 0; i < SAMPLES; i++) {
        if (uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0) {
            float depth = texture(u_DepthTex, uv).r;
            float isSky = step(0.99999, depth);
            accum += isSky * illuminationDecay;
        }
        uv -= delta;
        illuminationDecay *= 0.89;
    }

    float rays = (accum / float(SAMPLES)) * u_Intensity * radialFalloff;
    vec3 rayColorSrgb = pow(max(u_RayColor, vec3(1e-5)), vec3(1.0 / 2.2));
    fragColor = vec4(rayColorSrgb * rays, 1.0);
}
