#version 330 core

#import <solace:include/solace_common.glsl>

in vec2 v_Ndc;

uniform mat4 u_InvViewProj;
uniform vec3 u_SolaceSunDir;
uniform float u_SolaceDayFactor;
uniform float u_SolaceRainStrength;
uniform float u_SolaceTime;
uniform int u_SolaceCloudsEnabled;
uniform int u_SolaceDimension;
uniform int u_SolaceToneMappingMode;
uniform float u_SolaceSaturation;

out vec4 fragColor;

void main() {
    vec4 worldFar = u_InvViewProj * vec4(v_Ndc, 1.0, 1.0);
    vec3 dir = solaceSafeNormalize(worldFar.xyz / max(worldFar.w, 1e-5));

    vec3 skyLin = solaceEvaluateSky(
        dir,
        u_SolaceSunDir,
        u_SolaceDayFactor,
        u_SolaceRainStrength,
        u_SolaceTime,
        u_SolaceCloudsEnabled,
        u_SolaceDimension,
        true
    );

    vec3 mapped = (u_SolaceToneMappingMode == 1) ? solaceAcesFilmic(skyLin * 1.15) : clamp(skyLin, 0.0, 1.0);
    mapped = solaceApplySaturation(mapped, u_SolaceSaturation);
    vec3 srgb = pow(max(mapped, vec3(1e-5)), vec3(1.0 / 2.2));

    fragColor = vec4(srgb, 1.0);
}
