#version 330 core

#ifndef MAX_TEXTURE_LOD_BIAS
#define MAX_TEXTURE_LOD_BIAS 4
#endif

#import <sodium:include/fog.glsl>
#import <sodium:include/chunk_material.glsl>
#import <solace:include/solace_common.glsl>

in vec4 v_Color;
in vec4 v_BaseColor;
in vec2 v_LightCoord;
in vec2 v_TexCoord;
in vec3 v_WorldRelPos;
flat in uint v_Material;

#ifdef USE_FOG
in float v_FragDistance;
#endif

uniform sampler2D u_BlockTex;
uniform sampler2DShadow u_SolaceShadowMap;

uniform vec4 u_FogColor;
uniform float u_FogStart;
uniform float u_FogEnd;

uniform int u_SolaceDimension;
uniform mat4 u_SolaceShadowMatrix;
uniform vec3 u_SolaceSunDir;
uniform vec3 u_SolaceLightDir;
uniform vec3 u_SolaceLightColor;
uniform vec3 u_SolaceAmbientColor;
uniform vec3 u_SolaceCameraMod;
uniform float u_SolaceCameraY;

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

uniform int u_SolaceEnhancedWater;
uniform float u_SolaceWaterWaveStrength;
uniform int u_SolaceCustomSky;
uniform int u_SolaceCloudsEnabled;
uniform int u_SolaceUseSkyFog;

out vec4 fragColor;

float sampleSolaceShadow(vec3 worldRelPos, vec3 surfaceNormal, float ndotl, float isFoliage) {
    if (u_SolaceShadowEnabled == 0 || u_SolaceShadowVisibility <= 0.001 || u_SolaceShadowStrength <= 0.001) {
        return 1.0;
    }

    float horizDist = length(worldRelPos.xz);
    float distFade = 1.0 - smoothstep(u_SolaceShadowDistance * 0.78, u_SolaceShadowDistance * 0.98, horizDist);
    if (distFade <= 0.001) {
        return 1.0;
    }

    float cosTheta = clamp(ndotl, 0.0, 1.0);
    float slope = 1.0 - cosTheta;
    float sinTheta = sqrt(max(0.0, 1.0 - cosTheta * cosTheta));
    float texelSize = (2.0 * u_SolaceShadowDistance) / max(u_SolaceShadowMapSize, 1.0);

    // Offset receiver along geometric surface normal before projection to eliminate grazing-angle self-shadowing
    // and diagonal acne stripes without detaching contact shadows.
    float normalOffset = texelSize * mix(0.70, 1.35, sinTheta) * (1.0 - isFoliage * 0.85);
    vec3 biasedPos = worldRelPos + surfaceNormal * normalOffset;

    vec4 shadowClip = u_SolaceShadowMatrix * vec4(biasedPos, 1.0);
    // Orthographic shadow matrix always produces w == 1.0.
    vec3 proj = shadowClip.xyz * 0.5 + 0.5;

    float edge = max(abs(proj.x - 0.5), abs(proj.y - 0.5));
    float edgeFade = 1.0 - smoothstep(0.42, 0.495, edge);
    if (edgeFade <= 0.001 || proj.z <= 0.0 || proj.z >= 1.0) {
        return 1.0;
    }

    float depthRange = max(u_SolaceShadowDistance * 2.5, 160.0);
    float worldBias = texelSize * mix(0.35, 0.90, slope) + isFoliage * (texelSize * 0.80 + 0.05);
    float bias = worldBias / (2.0 * depthRange);
    float compareDepth = proj.z - bias;

    float lit;
    if (u_SolaceShadowFilterMode == 0) {
        lit = texture(u_SolaceShadowMap, vec3(proj.xy, compareDepth));
    } else {
        vec2 texel = vec2(1.0 / max(u_SolaceShadowMapSize, 1.0));
        float sum = 0.0;
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                sum += texture(u_SolaceShadowMap, vec3(proj.xy + vec2(x, y) * texel, compareDepth));
            }
        }
        lit = sum * (1.0 / 9.0);
    }

    return mix(1.0, lit, distFade * edgeFade * clamp(u_SolaceShadowStrength, 0.0, 1.0));
}

vec4 applyAtmosphericFog(vec4 color, float fragDist, vec3 worldRelPos) {
#ifdef USE_FOG
    vec4 baseFog = u_FogColor;

    if (u_SolaceUseSkyFog != 0 && u_SolaceCustomSky != 0 && u_FogEnd > 16.0 && fragDist > 0.5) {
        vec3 viewDir = solaceSafeNormalize(worldRelPos);
        vec3 skyFogLin = solaceEvaluateSky(
            vec3(viewDir.x, max(viewDir.y, 0.02), viewDir.z),
            u_SolaceSunDir,
            u_SolaceDayFactor,
            u_SolaceRainStrength,
            u_SolaceTime,
            0,
            u_SolaceDimension,
            false
        );
        vec3 skyFogMapped = (u_SolaceToneMappingMode == 1) ? solaceAcesFilmic(skyFogLin * 1.15) : clamp(skyFogLin, 0.0, 1.0);
        skyFogMapped = solaceApplySaturation(skyFogMapped, u_SolaceSaturation);
        vec3 skyFogSrgb = pow(max(skyFogMapped, vec3(1e-5)), vec3(1.0 / 2.2));

        // Gentle atmospheric height haze that stays clear at high altitudes and softens distant valleys.
        float worldY = u_SolaceCameraY + worldRelPos.y;
        float heightFactor = exp(-max(worldY - 62.0, 0.0) * 0.015);
        float hazeAmount = (1.0 - exp(-fragDist * mix(0.0022, 0.0055, u_SolaceRainStrength))) * mix(0.32, 0.65, heightFactor);
        color.rgb = mix(color.rgb, skyFogSrgb, clamp(hazeAmount * baseFog.a, 0.0, 0.72));
        baseFog.rgb = mix(baseFog.rgb, skyFogSrgb, 0.85);
    }

    return _linearFog(color, fragDist, baseFog, u_FogStart, u_FogEnd);
#else
    return color;
#endif
}

void main() {
    // Compute derivatives in uniform control flow BEFORE any conditional discard (GLSL 3.30 §8.8).
    vec3 dpdx = dFdx(v_WorldRelPos);
    vec3 dpdy = dFdy(v_WorldRelPos);
    float pixelFootprint = max(length(dpdx.xz), length(dpdy.xz));
    vec3 rawNormal = cross(dpdx, dpdy);
    float normalLen2 = dot(rawNormal, rawNormal);
    vec3 N = (normalLen2 > 1e-10) ? rawNormal * inversesqrt(normalLen2) : vec3(0.0, 1.0, 0.0);
    if (!gl_FrontFacing) {
        N = -N;
    }

    float lodBias = _material_use_mips(v_Material) ? 0.0 : float(-MAX_TEXTURE_LOD_BIAS);
    vec4 texColor = texture(u_BlockTex, v_TexCoord, lodBias);

#ifdef USE_FRAGMENT_DISCARD
    if (texColor.a * v_BaseColor.a < _material_alpha_cutoff(v_Material)) {
        discard;
    }
#endif

    float isFoliage = ((v_Material & (SOLACE_MAT_WAVING_LEAVES | SOLACE_MAT_WAVING_PLANT)) != 0u) ? 1.0 : 0.0;
    float isEmissive = ((v_Material & SOLACE_MAT_EMISSIVE) != 0u) ? 1.0 : 0.0;
    bool isWater = (v_Material & SOLACE_MAT_WATER) != 0u;
    bool waterActive = isWater && u_SolaceEnhancedWater != 0 && u_SolaceDimension == 0;
    bool wetnessActive = u_SolaceDimension == 0 && u_SolaceRainStrength > 0.001 && u_SolaceWetnessStrength > 0.001;

    vec3 lightNormal = mix(N, vec3(0.0, 1.0, 0.0), isFoliage * 0.72);

    float blockLight = clamp((v_LightCoord.x - 0.03125) / 0.9375, 0.0, 1.0);
    float skyLight = clamp((v_LightCoord.y - 0.03125) / 0.9375, 0.0, 1.0);

    vec3 albedo = max(texColor.rgb * v_BaseColor.rgb, vec3(0.0));
    float alpha = texColor.a * v_BaseColor.a;

#ifdef USE_FOG
    float fragDist = v_FragDistance;
#else
    float fragDist = 0.0;
#endif

    // Enhanced animated water path with procedural ripples, Fresnel sky reflection, and sun glint.
    if (waterActive) {
        vec2 worldXZ = v_WorldRelPos.xz + u_SolaceCameraMod.xz;
        float waveAmp = max(0.0, u_SolaceWaterWaveStrength);
        vec3 rippleN = (waveAmp > 0.001)
            ? solaceWaterNormal(worldXZ, u_SolaceTime, waveAmp, fragDist, pixelFootprint)
            : vec3(0.0, 1.0, 0.0);

        vec3 V = solaceSafeNormalize(-v_WorldRelPos);
        float skyMask = smoothstep(0.08, 0.78, skyLight);

        vec3 waterBaseLin = pow(max(albedo, vec3(1e-5)), vec3(2.2)) * vec3(0.76, 0.92, 1.04);
        float distTint = smoothstep(4.0, 48.0, fragDist);
        vec3 deepWaterLin = mix(vec3(0.015, 0.055, 0.11), vec3(0.05, 0.18, 0.28), u_SolaceDayFactor);
        vec3 bodyLin = mix(waterBaseLin * mix(0.45, 1.08, max(skyLight, blockLight)), deepWaterLin, distTint * 0.55);

        // Subtle warm block light shimmer inside water near torches/glowstone.
        float blCurve = (blockLight > 0.0) ? pow(blockLight, 1.85) : 0.0;
        bodyLin += vec3(1.0, 0.56, 0.24) * blCurve * 0.28 * u_SolaceBlockLightWarmth;

        vec3 waterLin;
        float outAlpha;
        if (N.y < -0.5) {
            // Viewing water underside from underwater: keep ripple normal pointing downward and avoid opaque sky mirror.
            vec3 Nw = solaceSafeNormalize(N + vec3(rippleN.x * 0.65, 0.0, rippleN.z * 0.65));
            float ndotv = max(dot(Nw, V), 0.0);
            float rim = pow(max(1.0 - ndotv, 1e-4), 3.0);
            vec3 transmitCol = mix(deepWaterLin * 1.4, bodyLin * 1.25 + u_SolaceAmbientColor * 0.18 * skyMask, 0.55);
            waterLin = mix(transmitCol, bodyLin * 0.85, rim * 0.35);
            outAlpha = clamp(mix(0.32, 0.58, rim * 0.5 + distTint * 0.35), 0.28, 0.62);
        } else {
            // Perturb around the actual face normal so flowing water slopes are preserved.
            vec3 Nw = (abs(N.y) > 0.5)
                ? solaceSafeNormalize(N + vec3(rippleN.x * 0.85, 0.0, rippleN.z * 0.85))
                : solaceSafeNormalize(N + vec3(rippleN.x * 0.18, 0.0, rippleN.z * 0.18));

            float ndotv = max(dot(Nw, V), 0.0);
            float fresnel = 0.04 + 0.96 * pow(max(1.0 - ndotv, 1e-4), 4.2);

            float ndotl = dot(N, u_SolaceLightDir);
            float shadowTerm = (skyMask > 0.01) ? sampleSolaceShadow(v_WorldRelPos, N, ndotl, 0.0) : 1.0;

            vec3 reflDir = reflect(-V, Nw);
            reflDir.y = max(reflDir.y, 0.03);
            vec3 skyReflLin = solaceEvaluateSky(
                reflDir,
                u_SolaceSunDir,
                u_SolaceDayFactor,
                u_SolaceRainStrength,
                u_SolaceTime,
                u_SolaceCloudsEnabled,
                0,
                true
            ) * skyMask;

            waterLin = mix(bodyLin, skyReflLin, clamp(fresnel * (0.28 + 0.62 * skyMask), 0.0, 0.88));

            // Crisp sun/moon specular glint softened at far distance to prevent shimmering pixels.
            vec3 H = solaceSafeNormalize(u_SolaceLightDir + V);
            float specDist = clamp(max(smoothstep(20.0, 110.0, fragDist), smoothstep(0.18, 0.85, pixelFootprint)), 0.0, 1.0);
            float specExp = mix(140.0, 32.0, specDist);
            float specFade = mix(1.0, 0.28, specDist);
            float spec = pow(max(dot(Nw, H), 1e-4), specExp) * shadowTerm * u_SolaceShadowVisibility * skyMask;
            waterLin += u_SolaceLightColor * spec * (1.85 * specFade);
            outAlpha = clamp(mix(0.46, 0.90, clamp(fresnel * 0.85 + distTint * 0.35, 0.0, 1.0)), 0.42, 0.92);
        }

        vec3 mapped = (u_SolaceToneMappingMode == 1) ? solaceAcesFilmic(waterLin * 1.04) : clamp(waterLin, 0.0, 1.0);
        mapped = solaceApplySaturation(mapped, u_SolaceSaturation);
        vec3 srgb = pow(max(mapped, vec3(1e-5)), vec3(1.0 / 2.2));

        fragColor = applyAtmosphericFog(vec4(srgb, outAlpha), fragDist, v_WorldRelPos);
        return;
    }

    // Fallback path when vanilla light/tonemap is selected and no active Solace lighting effects apply.
    if (u_SolaceToneMappingMode == 0 && u_SolaceShadowEnabled == 0 && !wetnessActive) {
        vec4 vanillaColor = vec4(texColor.rgb * v_Color.rgb, alpha);
        fragColor = applyAtmosphericFog(vanillaColor, fragDist, v_WorldRelPos);
        return;
    }

    vec3 albedoLin = pow(max(albedo, vec3(1e-5)), vec3(2.2));

    float blCurve = (blockLight > 0.0) ? pow(blockLight, 1.85) : 0.0;
    vec3 torchColor = mix(vec3(1.0, 0.95, 0.88), vec3(1.0, 0.56, 0.24), clamp(u_SolaceBlockLightWarmth, 0.0, 1.5) * 0.78);
    float torchBoost = blCurve * (0.65 + 0.55 * u_SolaceBlockLightWarmth);

    vec3 litLin;

    if (u_SolaceDimension == 0) {
        float ndotl = dot(lightNormal, u_SolaceLightDir);
        float diffuseMask = mix(smoothstep(-0.08, 0.28, ndotl), 0.75 + 0.25 * max(ndotl, 0.0), isFoliage);
        float skyMask = smoothstep(0.12, 0.88, skyLight);

        float shadowTerm = 1.0;
        if (skyMask > 0.01) {
            shadowTerm = sampleSolaceShadow(v_WorldRelPos, N, ndotl, isFoliage);
        }

        float sunDirectFactor = diffuseMask * shadowTerm * u_SolaceShadowVisibility * skyMask;
        float warmthMix = clamp(u_SolaceSunWarmth, 0.0, 1.5);
        vec3 warmSun = mix(vec3(1.0), u_SolaceLightColor, clamp(0.45 + warmthMix * 0.55, 0.0, 1.25));
        vec3 coolBase = mix(vec3(0.06, 0.09, 0.18), vec3(0.76, 0.82, 0.94), u_SolaceDayFactor);
        vec3 coolShadow = mix(coolBase, u_SolaceAmbientColor, clamp(0.45 + u_SolaceShadowStrength * 0.45, 0.0, 1.0));

        float shadowDarken = mix(1.0, 1.0 - 0.58 * u_SolaceShadowStrength, skyMask);
        vec3 directLight = warmSun * (1.06 * u_SolaceDayFactor + 0.26 * (1.0 - u_SolaceDayFactor)) * sunDirectFactor;
        vec3 ambientFill = coolShadow * (0.36 + 0.64 * shadowDarken) * (0.28 + 0.72 * skyLight);
        float ambientScale = mix(0.62, 0.88, u_SolaceDayFactor);

        vec3 outdoors = albedoLin * (ambientFill * ambientScale + directLight * 0.86);
        if (skyMask < 0.999) {
            vec3 vanillaLin = pow(max(texColor.rgb * v_Color.rgb, vec3(1e-5)), vec3(2.2));
            vec3 caveBase = vanillaLin * 0.92 + albedoLin * torchColor * torchBoost * 0.62;
            litLin = mix(caveBase, outdoors + albedoLin * torchColor * torchBoost * 0.58, skyMask);
        } else {
            litLin = outdoors + albedoLin * torchColor * torchBoost * 0.58;
        }

        litLin += albedoLin * (isEmissive * 0.48);

        if (wetnessActive && skyLight > 0.45 && N.y > 0.50) {
            float foliageDamp = 1.0 - isFoliage * 0.70;
            float wet = u_SolaceRainStrength * smoothstep(0.45, 0.85, skyLight) * smoothstep(0.50, 0.85, N.y) * foliageDamp;
            wet *= clamp(u_SolaceWetnessStrength, 0.0, 1.5);

            vec2 worldXZ = v_WorldRelPos.xz + u_SolaceCameraMod.xz;
            // Exact dyadic frequencies (0.375, 1.125, 6.50) wrap with integer periods (24, 72, 416) over 64 blocks.
            float puddleNoise = solacePeriodicValueNoise(worldXZ * 0.375, 24.0) * 0.65 + solacePeriodicValueNoise(worldXZ * 1.125, 72.0) * 0.35;
            float puddle = smoothstep(0.48, 0.72, puddleNoise) * smoothstep(0.85, 0.98, N.y);

            float darken = mix(1.0, 0.72 - 0.14 * puddle, clamp(wet, 0.0, 1.0));
            litLin *= darken;

            vec3 V = solaceSafeNormalize(-v_WorldRelPos);
            float ndotv = max(dot(N, V), 0.0);
            float fresnel = pow(max(1.0 - ndotv, 1e-4), 4.0) * 0.85 + 0.15;
            float ripple = solacePeriodicValueNoise(worldXZ * 6.5 + vec2(u_SolaceTime * 1.8, -u_SolaceTime * 1.4), 416.0);
            vec3 skyRefl = solaceEvaluateSky(reflect(-V, N), u_SolaceSunDir, u_SolaceDayFactor, u_SolaceRainStrength, u_SolaceTime, 0, 0, false);
            float reflWeight = wet * fresnel * (0.14 + 0.42 * puddle + 0.06 * ripple);
            litLin = mix(litLin, skyRefl, clamp(reflWeight, 0.0, 0.62));

            vec3 H = solaceSafeNormalize(u_SolaceLightDir + V);
            float specPower = mix(24.0, 72.0, puddle);
            float spec = pow(max(dot(N, H), 1e-4), specPower) * shadowTerm * u_SolaceShadowVisibility;
            litLin += u_SolaceLightColor * spec * wet * (0.18 + 0.35 * puddle);
        }
    } else if (u_SolaceDimension == 1) {
        vec3 vanillaLin = pow(max(texColor.rgb * v_Color.rgb, vec3(1e-5)), vec3(2.2));
        vec3 netherAmbient = vec3(1.06, 0.82, 0.72);
        litLin = vanillaLin * netherAmbient + albedoLin * vec3(1.0, 0.44, 0.16) * torchBoost * 0.48;
        litLin += albedoLin * (isEmissive * 0.55);
    } else {
        vec3 vanillaLin = pow(max(texColor.rgb * v_Color.rgb, vec3(1e-5)), vec3(2.2));
        vec3 endAmbient = vec3(0.88, 0.84, 1.08);
        litLin = vanillaLin * endAmbient + albedoLin * torchColor * torchBoost * 0.52;
        litLin += albedoLin * (isEmissive * 0.42);
    }

    float exposure = (u_SolaceDimension == 1) ? 1.18 : 1.04;
    vec3 mappedLin = (u_SolaceToneMappingMode == 1) ? solaceAcesFilmic(litLin * exposure) : clamp(litLin, 0.0, 1.0);
    mappedLin = solaceApplySaturation(mappedLin, u_SolaceSaturation);
    vec3 finalSrgb = pow(max(mappedLin, vec3(1e-5)), vec3(1.0 / 2.2));

    fragColor = applyAtmosphericFog(vec4(finalSrgb, alpha), fragDist, v_WorldRelPos);
}
