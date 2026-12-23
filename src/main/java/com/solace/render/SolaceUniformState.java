package com.solace.render;

import org.joml.Matrix4f;

/**
 * Per-frame uniform snapshot shared between the sky pass, shadow pass,
 * Sodium chunk shaders, and post-processing pipeline.
 */
public final class SolaceUniformState {
    public int dimensionType = 0; // 0 = Overworld, 1 = Nether, 2 = End

    public final Matrix4f shadowMatrix = new Matrix4f();
    public final float[] sunDir = {0.0f, 1.0f, 0.0f};
    public final float[] lightDir = {0.0f, 1.0f, 0.0f};
    public final float[] lightColor = {1.0f, 0.96f, 0.90f};
    public final float[] ambientColor = {0.42f, 0.50f, 0.65f};
    public final float[] cameraMod = {0.0f, 0.0f, 0.0f};
    public double cameraY = 64.0;

    public float timeSeconds = 0.0f;
    public float rainStrength = 0.0f;
    public float dayFactor = 1.0f;
    public float shadowVisibility = 0.0f;

    public int shadowEnabled = 0;
    public float shadowMapSize = 1024.0f;
    public float shadowDistance = 64.0f;
    public int shadowFilterMode = 1;
    public float shadowStrength = 0.65f;

    public int toneMappingMode = 1;
    public float sunWarmth = 1.0f;
    public float blockLightWarmth = 1.0f;
    public float saturation = 1.1f;

    public float waveStrength = 1.0f;
    public float wetnessStrength = 1.0f;

    public int enhancedWater = 1;
    public float waterWaveStrength = 1.0f;

    public int customSky = 1;
    public int cloudsEnabled = 1;
    public int useSkyFog = 1;

    public int bloomEnabled = 1;
    public float bloomStrength = 0.40f;
    public int godraysEnabled = 0;
    public float godraysStrength = 0.50f;
    public int fxaaEnabled = 1;
}
