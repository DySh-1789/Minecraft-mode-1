package com.solace;

import com.solace.config.ConfigManager;
import com.solace.config.SolaceConfig;
import com.solace.render.SolaceUniformState;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.joml.Vector3f;

public final class SolaceRuntime {
    private static final long START_NANOS = System.nanoTime();
    private static final float[] NOON_LIGHT = {1.00f, 0.96f, 0.89f};
    private static final float[] SUNSET_LIGHT = {1.00f, 0.56f, 0.28f};
    private static final float[] MOON_LIGHT = {0.26f, 0.36f, 0.62f};
    private static final float[] RAIN_LIGHT = {0.66f, 0.72f, 0.80f};

    private static final float[] DAY_AMBIENT = {0.42f, 0.52f, 0.70f};
    private static final float[] SUNSET_AMBIENT = {0.42f, 0.36f, 0.52f};
    private static final float[] NIGHT_AMBIENT = {0.065f, 0.095f, 0.175f};
    private static final float[] RAIN_AMBIENT = {0.38f, 0.43f, 0.52f};

    private static volatile boolean irisDetected = false;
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

    public static boolean hasBlindnessOrDarkness(Camera camera) {
        if (camera == null) {
            return false;
        }
        Entity entity = camera.getFocusedEntity();
        return entity instanceof LivingEntity living
                && (living.hasStatusEffect(StatusEffects.BLINDNESS)
                || living.hasStatusEffect(StatusEffects.DARKNESS));
    }

    private static void resetNonOverworldState(SolaceUniformState u, int dimensionType) {
        u.dimensionType = dimensionType;
        u.shadowEnabled = 0;
        u.shadowVisibility = 0.0f;
        u.rainStrength = 0.0f;
        u.useSkyFog = 0;
        u.dayFactor = 1.0f;
        u.sunDir[0] = 0.0f;
        u.sunDir[1] = 1.0f;
        u.sunDir[2] = 0.0f;
        u.lightDir[0] = 0.0f;
        u.lightDir[1] = 1.0f;
        u.lightDir[2] = 0.0f;
        SHADOW_LIGHT_DIR.set(0.0f, 1.0f, 0.0f);
        u.lightColor[0] = 1.0f;
        u.lightColor[1] = 1.0f;
        u.lightColor[2] = 1.0f;
        u.ambientColor[0] = 0.5f;
        u.ambientColor[1] = 0.5f;
        u.ambientColor[2] = 0.5f;
    }

    public static void updateFrame(ClientWorld world, double camX, double camY, double camZ) {
        SolaceConfig cfg = ConfigManager.get();
        SolaceUniformState u = UNIFORMS;

        u.timeSeconds = (float) (((System.nanoTime() - START_NANOS) * 1.0e-9) % 36000.0);
        u.cameraMod[0] = (float) floorMod64(camX);
        u.cameraMod[1] = (float) floorMod64(camY);
        u.cameraMod[2] = (float) floorMod64(camZ);
        u.cameraY = camY;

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

        u.enhancedWater = cfg.enhancedWater ? 1 : 0;
        u.waterWaveStrength = cfg.waterWaveStrength / 100.0f;
        u.customSky = cfg.customSky ? 1 : 0;
        u.cloudsEnabled = cfg.cloudsEnabled ? 1 : 0;

        u.bloomEnabled = cfg.bloomEnabled ? 1 : 0;
        u.bloomStrength = cfg.bloomStrength / 100.0f;
        u.godraysEnabled = cfg.godraysEnabled ? 1 : 0;
        u.godraysStrength = cfg.godraysStrength / 100.0f;
        u.fxaaEnabled = cfg.fxaaEnabled ? 1 : 0;

        if (world == null) {
            resetNonOverworldState(u, 0);
            return;
        }

        RegistryKey<World> key = world.getRegistryKey();
        if (key.equals(World.NETHER)) {
            resetNonOverworldState(u, 1);
            return;
        } else if (key.equals(World.END)) {
            resetNonOverworldState(u, 2);
            return;
        }

        u.dimensionType = 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        Camera cam = mc.gameRenderer != null ? mc.gameRenderer.getCamera() : null;
        CameraSubmersionType submersion = cam != null ? cam.getSubmersionType() : CameraSubmersionType.NONE;
        boolean submerged = submersion == CameraSubmersionType.WATER
                || submersion == CameraSubmersionType.LAVA
                || submersion == CameraSubmersionType.POWDER_SNOW;
        boolean blindOrDark = hasBlindnessOrDarkness(cam);
        boolean thickFog = world.getDimensionEffects().useThickFog(MathHelper.floor(camX), MathHelper.floor(camZ));
        u.useSkyFog = (cfg.customSky && !submerged && !blindOrDark && !thickFog) ? 1 : 0;

        float tickDelta = mc.getRenderTickCounter().getTickDelta(false);
        float rain = clamp01(world.getRainGradient(tickDelta));
        float thunder = clamp01(world.getThunderGradient(tickDelta));
        u.rainStrength = Math.max(rain, thunder * 0.85f);

        float skyAngle = world.getSkyAngleRadians(tickDelta);
        float sunX = (float) -Math.sin(skyAngle);
        float sunY = (float) Math.cos(skyAngle);
        float sunZ = 0.26f;
        float sunLen = (float) Math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ);
        sunX /= sunLen;
        sunY /= sunLen;
        sunZ /= sunLen;

        u.sunDir[0] = sunX;
        u.sunDir[1] = sunY;
        u.sunDir[2] = sunZ;

        u.dayFactor = smoothstep(-0.08f, 0.14f, sunY);

        float lx = sunY >= 0.0f ? sunX : -sunX;
        float ly = sunY >= 0.0f ? sunY : -sunY;
        float lz = sunY >= 0.0f ? sunZ : -sunZ;

        u.lightDir[0] = lx;
        u.lightDir[1] = ly;
        u.lightDir[2] = lz;

        float minElev = 0.12f;
        float sLx = lx;
        float sLy = Math.max(ly, minElev);
        float sLz = lz;
        float sLen = (float) Math.sqrt(sLx * sLx + sLy * sLy + sLz * sLz);
        SHADOW_LIGHT_DIR.set(sLx / sLen, sLy / sLen, sLz / sLen);

        float horizonFade = smoothstep(0.02f, 0.16f, ly);
        float nightWeight = mix(0.28f, 1.0f, u.dayFactor);
        float weatherFade = 1.0f - u.rainStrength * 0.65f;
        u.shadowVisibility = horizonFade * nightWeight * weatherFade;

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
