#version 330 core

#import <sodium:include/fog.glsl>
#import <solace:include/solace_common.glsl>

in vec4 v_Color;
in vec4 v_BaseColor;
in vec2 v_LightCoord;
in vec2 v_TexCoord;
in vec3 v_WorldRelPos;
in float v_FoliageFlag;
in float v_EmissiveFlag;

#ifdef USE_FOG
in float v_FragDistance;
#endif

in float v_MaterialMipBias;
#ifdef USE_FRAGMENT_DISCARD
in float v_MaterialAlphaCutoff;
#endif

uniform sampler2D u_BlockTex;
uniform sampler2DShadow u_SolaceShadowMap;

uniform vec4 u_FogColor;
uniform float u_FogStart;
uniform float u_FogEnd;

uniform int u_SolaceDimension;
uniform mat4 u_SolaceShadowMatrix;
uniform vec3 u_SolaceLightDir;
uniform vec3 u_SolaceLightColor;
uniform vec3 u_SolaceAmbientColor;
uniform vec3 u_SolaceCameraMod;

uniform float u_SolaceRainStrength;
uniform float u_SolaceDayFactor;
uniform float u_SolaceShadowVisibility;

uniform int u_SolaceShadowEnabled;
uniform float u_SolaceShadowMapSize;
uniform float u_SolaceShadowDistance;
uniform int u_SolaceShadowFilterMode;
uniform float u_SolaceShadowStrength;

uniform int u_SolaceToneMappingMode;
uniform float u_SolaceSunWarmth;
uniform float u_SolaceBlockLightWarmth;
uniform float u_SolaceSaturation;
uniform float u_SolaceWetnessStrength;
uniform float u_SolaceTime;

out vec4 fragColor;

float sampleSolaceShadow(vec3 worldRelPos, float ndotl, float isFoliage) {
    if (u_SolaceShadowEnabled == 0 || u_SolaceShadowVisibility <= 0.001 || u_SolaceShadowStrength <= 0.001) {
        return 1.0;
    }

    float horizDist = length(worldRelPos.xz);
    float distFade = 1.0 - smoothstep(u_SolaceShadowDistance * 0.78, u_SolaceShadowDistance * 0.98, horizDist);
    if (distFade <= 0.001) {
        return 1.0;
    }

    vec4 shadowClip = u_SolaceShadowMatrix * vec4(worldRelPos, 1.0);
    vec3 proj = (shadowClip.xyz / shadowClip.w) * 0.5 + 0.5;

    float edge = max(abs(proj.x - 0.5), abs(proj.y - 0.5));
    float edgeFade = 1.0 - smoothstep(0.42, 0.495, edge);
    if (edgeFade <= 0.001 || proj.z <= 0.0 || proj.z >= 1.0) {
        return 1.0;
    }

    float slope = 1.0 - max(ndotl, 0.0);
    float bias = max(0.0012 * slope, 0.00035) + isFoliage * 0.0005;
    float compareDepth = proj.z - bias;

    float lit;
    if (u_SolaceShadowFilterMode == 0) {
        lit = texture(u_SolaceShadowMap, vec3(proj.xy, compareDepth));
    } else {
        vec2 texel = vec2(1.0 / u_SolaceShadowMapSize);
        float sum = 0.0;
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                sum += texture(u_SolaceShadowMap, vec3(proj.xy + vec2(x, y) * texel, compareDepth));
            }
        }
        lit = sum * (1.0 / 9.0);
    }

    return mix(1.0, lit, distFade * edgeFade);
}

void main() {
    vec4 texColor = texture(u_BlockTex, v_TexCoord, v_MaterialMipBias);

#ifdef USE_FRAGMENT_DISCARD
    if (texColor.a * v_BaseColor.a < v_MaterialAlphaCutoff) {
        discard;
    }
#endif

    // Compute world-space flat normal from screen-space derivatives (zero vertex attribute overhead).
    vec3 dpdx = dFdx(v_WorldRelPos);
    vec3 dpdy = dFdy(v_WorldRelPos);
    vec3 rawNormal = cross(dpdx, dpdy);
    float normalLen2 = dot(rawNormal, rawNormal);
    vec3 N = (normalLen2 > 1e-10) ? rawNormal * inversesqrt(normalLen2) : vec3(0.0, 1.0, 0.0);
    if (!gl_FrontFacing) {
        N = -N;
    }
    vec3 lightNormal = mix(N, vec3(0.0, 1.0, 0.0), v_FoliageFlag * 0.72);

    float blockLight = clamp((v_LightCoord.x - 0.03125) / 0.9375, 0.0, 1.0);
    float skyLight = clamp((v_LightCoord.y - 0.03125) / 0.9375, 0.0, 1.0);

    vec3 albedo = max(texColor.rgb * v_BaseColor.rgb, vec3(0.0));
    float alpha = texColor.a * v_BaseColor.a;

#ifdef USE_FOG
    float fragDist = v_FragDistance;
#else
    float fragDist = 0.0;
#endif

    // Fallback path when vanilla light/tonemap is selected.
    if (u_SolaceToneMappingMode == 0 && u_SolaceShadowEnabled == 0 && u_SolaceWetnessStrength <= 0.001) {
        vec4 vanillaColor = vec4(texColor.rgb * v_Color.rgb, alpha);
        fragColor = _linearFog(vanillaColor, fragDist, u_FogColor, u_FogStart, u_FogEnd);
        return;
    }

    vec3 albedoLin = pow(max(albedo, vec3(1e-5)), vec3(2.2));
    vec3 vanillaLin = pow(max(texColor.rgb * v_Color.rgb, vec3(1e-5)), vec3(2.2));

    // Warm colored block light (torches, lanterns, lava, glowing blocks).
    float blCurve = pow(max(blockLight, 1e-4), 1.85);
    vec3 torchColor = mix(vec3(1.0, 0.95, 0.88), vec3(1.0, 0.56, 0.24), clamp(u_SolaceBlockLightWarmth, 0.0, 1.5) * 0.78);
    float torchBoost = blCurve * (0.65 + 0.55 * u_SolaceBlockLightWarmth);

    vec3 litLin;

    if (u_SolaceDimension == 0) {
        // OVERWORLD: sun/moon shadows + warm key light + cool sky fill + colored block light.
        float ndotl = dot(lightNormal, u_SolaceLightDir);
        float diffuseMask = mix(smoothstep(-0.08, 0.28, ndotl), 0.75 + 0.25 * max(ndotl, 0.0), v_FoliageFlag);
        float skyMask = smoothstep(0.12, 0.88, skyLight);

        float shadowTerm = 1.0;
        if (skyMask > 0.01) {
            shadowTerm = sampleSolaceShadow(v_WorldRelPos, ndotl, v_FoliageFlag);
        }

        // Preserve vanilla smoothness in dark caves while bringing full depth outdoors.
        float sunDirectFactor = diffuseMask * shadowTerm * u_SolaceShadowVisibility * skyMask;
        float warmthMix = clamp(u_SolaceSunWarmth, 0.0, 1.5);
        vec3 warmSun = mix(vec3(1.0), u_SolaceLightColor, clamp(0.45 + warmthMix * 0.55, 0.0, 1.25));
        vec3 coolShadow = mix(vec3(0.86, 0.90, 0.98), u_SolaceAmbientColor, clamp(0.45 + u_SolaceShadowStrength * 0.45, 0.0, 1.0));

        float shadowDarken = mix(1.0, 1.0 - 0.54 * u_SolaceShadowStrength, skyMask);
        vec3 directLight = warmSun * (1.28 * u_SolaceDayFactor + 0.55 * (1.0 - u_SolaceDayFactor)) * sunDirectFactor;
        vec3 ambientFill = coolShadow * (0.38 + 0.62 * shadowDarken) * (0.35 + 0.65 * skyLight);

        // Combine outdoors shading cleanly on top of vanilla brightness so AO & caves remain legible.
        vec3 outdoors = albedoLin * (ambientFill * 1.15 + directLight * 0.92);
        vec3 caveBase = vanillaLin * 0.92 + albedoLin * torchColor * torchBoost * 0.62;
        litLin = mix(caveBase, outdoors + albedoLin * torchColor * torchBoost * 0.58, skyMask);

        // Subtle emissive lift for bright light blocks (torches, lanterns, glowstone, froglights).
        litLin += albedoLin * (v_EmissiveFlag * 0.42);

        // Rain wetness & puddle reflections on upward sky-exposed surfaces.
        if (u_SolaceRainStrength > 0.001 && u_SolaceWetnessStrength > 0.001 && skyLight > 0.45 && N.y > 0.50) {
            float foliageDamp = 1.0 - v_FoliageFlag * 0.70;
            float wet = u_SolaceRainStrength * smoothstep(0.45, 0.85, skyLight) * smoothstep(0.50, 0.85, N.y) * foliageDamp;
            wet *= clamp(u_SolaceWetnessStrength, 0.0, 1.5);

            vec2 worldXZ = v_WorldRelPos.xz + u_SolaceCameraMod.xz;
            float puddleNoise = solaceValueNoise(worldXZ * 0.35) * 0.65 + solaceValueNoise(worldXZ * 1.15) * 0.35;
            float puddle = smoothstep(0.48, 0.72, puddleNoise) * smoothstep(0.85, 0.98, N.y);

            // Physically-motivated darkening of wet porous blocks.
            float darken = mix(1.0, 0.72 - 0.14 * puddle, clamp(wet, 0.0, 1.0));
            litLin *= darken;

            // Fresnel sky reflection + subtle ripple glint.
            vec3 V = normalize(-v_WorldRelPos);
            float ndotv = max(dot(N, V), 0.0);
            float fresnel = pow(max(1.0 - ndotv, 1e-4), 4.0) * 0.85 + 0.15;
            float ripple = solaceValueNoise(worldXZ * 6.5 + vec2(u_SolaceTime * 1.8, -u_SolaceTime * 1.4));
            vec3 skyRefl = mix(vec3(0.32, 0.38, 0.48), u_FogColor.rgb * u_FogColor.rgb + vec3(0.10, 0.12, 0.16), 0.55);
            float reflWeight = wet * fresnel * (0.14 + 0.42 * puddle + 0.06 * ripple);
            litLin = mix(litLin, skyRefl, clamp(reflWeight, 0.0, 0.62));

            // Soft specular sun/moon sheen on wet blocks.
            vec3 H = normalize(u_SolaceLightDir + V);
            float specPower = mix(24.0, 72.0, puddle);
            float spec = pow(max(dot(N, H), 1e-4), specPower) * shadowTerm * u_SolaceShadowVisibility;
            litLin += u_SolaceLightColor * spec * wet * (0.18 + 0.35 * puddle);
        }
    } else if (u_SolaceDimension == 1) {
        // NETHER: warm atmospheric crimson/amber tint + vibrant lava/glowstone block light (no shadow map).
        vec3 netherAmbient = vec3(1.06, 0.82, 0.72);
        litLin = vanillaLin * netherAmbient + albedoLin * vec3(1.0, 0.44, 0.16) * torchBoost * 0.48;
        litLin += albedoLin * (v_EmissiveFlag * 0.50);
    } else {
        // END: cool indigo/violet ambient mood + contrasting warm torches (no shadow map).
        vec3 endAmbient = vec3(0.88, 0.84, 1.08);
        litLin = vanillaLin * endAmbient + albedoLin * torchColor * torchBoost * 0.52;
        litLin += albedoLin * (v_EmissiveFlag * 0.38);
    }

    vec3 mappedLin;
    if (u_SolaceToneMappingMode == 1) {
        mappedLin = solaceAcesFilmic(litLin * 1.18);
    } else {
        mappedLin = clamp(litLin, 0.0, 1.0);
    }

    vec3 finalSrgb = pow(max(mappedLin, vec3(1e-5)), vec3(1.0 / 2.2));
    finalSrgb = solaceApplySaturation(finalSrgb, u_SolaceSaturation);

    vec4 outColor = vec4(finalSrgb, alpha);
    fragColor = _linearFog(outColor, fragDist, u_FogColor, u_FogStart, u_FogEnd);
}
