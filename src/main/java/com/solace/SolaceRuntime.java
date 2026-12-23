package com.solace;

import com.solace.config.ConfigManager;
import com.solace.config.SolaceConfig;
import com.solace.render.SolaceUniformState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;
import org.joml.Vector3f;

public final class SolaceRuntime {
    private static final long START_NANOS = System.nanoTime();
    private static final float[] NOON_LIGHT = {1.00f, 0.96f, 0.89f};
    private static final float[] SUNSET_LIGHT = {1.00f, 0.56f, 0.28f};
    private static final float[] MOON_LIGHT = {0.48f, 0.58f, 0.82f};
    private static final float[] RAIN_LIGHT = {0.66f, 0.72f, 0.80f};

    private static final float[] DAY_AMBIENT = {0.46f, 0.56f, 0.74f};
    private static final float[] SUNSET_AMBIENT = {0.42f, 0.36f, 0.52f};
    private static final float[] NIGHT_AMBIENT = {0.20f, 0.26f, 0.42f};
    private static final float[] RAIN_AMBIENT = {0.38f, 0.43f, 0.52f};

    private static boolean irisDetected = false;
    private static final SolaceUniformState UNIFORMS = new SolaceUniformState();
    private static final Vector3f SHADOW_LIGHT_DIR = new Vector3f(0.0f, 1.0f, 0.0f);

    private SolaceRuntime() {
    }

    public static void setIrisDetected(boolean detected) {
        irisDetected = detected;
    }

    public static boolean isIrisDetected() {
        return irisDetected;
    }

    public static boolean isActive() {
        return !irisDetected && ConfigManager.get().enabled;
    }

    public static SolaceUniformState getUniforms() {
        return UNIFORMS;
    }

    public static Vector3f getShadowLightDir() {
        return SHADOW_LIGHT_DIR;
    }

    public static void updateFrame(ClientWorld world, double camX, double camY, double camZ) {
        SolaceConfig cfg = ConfigManager.get();
        SolaceUniformState u = UNIFORMS;

        u.timeSeconds = (float) (((System.nanoTime() - START_NANOS) * 1.0e-9) % 36000.0);
        u.cameraMod[0] = (float) floorMod64(camX);
        u.cameraMod[1] = (float) floorMod64(camY);
        u.cameraMod[2] = (float) floorMod64(camZ);

        u.toneMappingMode = cfg.toneMapping.shaderMode;
        u.sunWarmth = cfg.sunWarmth / 100.0f;
        u.blockLightWarmth = cfg.blockLightWarmth / 100.0f;
        u.saturation = cfg.saturation / 100.0f;
        u.waveStrength = cfg.wavingFoliage ? (cfg.wavingStrength / 100.0f) : 0.0f;
        u.wetnessStrength = cfg.wetSurfaces ? (cfg.wetnessStrength / 100.0f) : 0.0f;
        u.shadowDistance = cfg.shadowDistance;
        u.shadowFilterMode = cfg.shadowFilter.shaderMode;
        u.shadowStrength = cfg.shadowStrength / 100.0f;
        u.shadowMapSize = Math.max(1.0f, (float) cfg.shadowQuality.resolution);

        if (world == null) {
            u.dimensionType = 0;
            u.shadowEnabled = 0;
            u.rainStrength = 0.0f;
            u.shadowVisibility = 0.0f;
            return;
        }

        RegistryKey<World> key = world.getRegistryKey();
        if (key.equals(World.NETHER)) {
            u.dimensionType = 1;
            u.shadowEnabled = 0;
            u.shadowVisibility = 0.0f;
            u.rainStrength = 0.0f;
            return;
        } else if (key.equals(World.END)) {
            u.dimensionType = 2;
            u.shadowEnabled = 0;
            u.shadowVisibility = 0.0f;
            u.rainStrength = 0.0f;
            return;
        }

        u.dimensionType = 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        float tickDelta = mc.getRenderTickCounter().getTickDelta(false);
        float rain = clamp01(world.getRainGradient(tickDelta));
        float thunder = clamp01(world.getThunderGradient(tickDelta));
        u.rainStrength = Math.max(rain, thunder * 0.85f);

        // Compute sun direction from Minecraft's sky angle (0 = noon, PI/2 = sunset, 3*PI/2 = sunrise).
        // Slight Z tilt gives sculptural shadows even at solar noon.
        float skyAngle = world.getSkyAngleRadians(tickDelta);
        float sunX = (float) -Math.sin(skyAngle);
        float sunY = (float) Math.cos(skyAngle);
        float sunZ = 0.26f;
        float sunLen = (float) Math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ);
        sunX /= sunLen;
        sunY /= sunLen;
        sunZ /= sunLen;

        u.dayFactor = smoothstep(-0.08f, 0.14f, sunY);

        // Active directional caster: sun by day, moon by night.
        float lx = sunY >= 0.0f ? sunX : -sunX;
        float ly = sunY >= 0.0f ? sunY : -sunY;
        float lz = sunY >= 0.0f ? sunZ : -sunZ;

        u.lightDir[0] = lx;
        u.lightDir[1] = ly;
        u.lightDir[2] = lz;

        // Clamp elevation slightly above horizon for the shadow camera matrix to avoid infinite stretching.
        float minElev = 0.12f;
        float sLx = lx;
        float sLy = Math.max(ly, minElev);
        float sLz = lz;
        float sLen = (float) Math.sqrt(sLx * sLx + sLy * sLy + sLz * sLz);
        SHADOW_LIGHT_DIR.set(sLx / sLen, sLy / sLen, sLz / sLen);

        float horizonFade = smoothstep(0.02f, 0.16f, ly);
        float nightWeight = mix(0.45f, 1.0f, u.dayFactor);
        float weatherFade = 1.0f - u.rainStrength * 0.65f;
        u.shadowVisibility = horizonFade * nightWeight * weatherFade;

        // Color ramps for sun/moon and cool sky ambient fill.
        float goldenFactor = 1.0f - smoothstep(0.02f, 0.42f, Math.max(0.0f, sunY));
        for (int i = 0; i < 3; i++) {
            float sunCol = mix(NOON_LIGHT[i], SUNSET_LIGHT[i], goldenFactor);
            float col = mix(MOON_LIGHT[i], sunCol, u.dayFactor);
            col = mix(col, RAIN_LIGHT[i], u.rainStrength * 0.72f);
            u.lightColor[i] = col;

            float ambDay = mix(DAY_AMBIENT[i], SUNSET_AMBIENT[i], goldenFactor * 0.75f);
            float amb = mix(NIGHT_AMBIENT[i], ambDay, u.dayFactor);
            amb = mix(amb, RAIN_AMBIENT[i], u.rainStrength * 0.65f);
            u.ambientColor[i] = amb;
        }
    }

    private static double floorMod64(double value) {
        return value - Math.floor(value / 64.0) * 64.0;
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }
}
