#version 330 core

in vec2 v_Uv;

uniform sampler2D u_ColorTex;

out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / vec2(textureSize(u_ColorTex, 0));
    vec3 c0 = texture(u_ColorTex, v_Uv + texel * vec2(-0.5, -0.5)).rgb;
    vec3 c1 = texture(u_ColorTex, v_Uv + texel * vec2( 0.5, -0.5)).rgb;
    vec3 c2 = texture(u_ColorTex, v_Uv + texel * vec2(-0.5,  0.5)).rgb;
    vec3 c3 = texture(u_ColorTex, v_Uv + texel * vec2( 0.5,  0.5)).rgb;
    vec3 srgb = (c0 + c1 + c2 + c3) * 0.25;

    vec3 lin = pow(max(srgb, vec3(1e-5)), vec3(2.2));
    float luma = dot(lin, vec3(0.2126, 0.7152, 0.0722));
    float mask = smoothstep(0.72, 1.0, luma);

    // Slightly emphasize warm emissive sources (torches, lava, sunset sun) in linear space.
    // Keep linear energy clamped for RGBA8 additive bloom compositing without gamma-lifting faint halos.
    float warmBoost = 1.0 + clamp((lin.r - lin.b) * 0.35, 0.0, 0.35);
    vec3 glow = clamp(lin * mask * warmBoost, 0.0, 1.0);
    fragColor = vec4(glow, 1.0);
}
