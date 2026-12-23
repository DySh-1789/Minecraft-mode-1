package com.solace.config;

import net.caffeinemc.mods.sodium.client.gui.options.TextProvider;
import net.minecraft.text.Text;

public class SolaceConfig {
    public boolean enabled = true;

    // Shadows (Overworld)
    public ShadowQuality shadowQuality = ShadowQuality.MEDIUM;
    public int shadowDistance = 64;
    public ShadowFilter shadowFilter = ShadowFilter.PCF_3X3;
    public int shadowStrength = 65;

    // Lighting & Tone Mapping
    public ToneMappingMode toneMapping = ToneMappingMode.ACES;
    public int sunWarmth = 100;
    public int blockLightWarmth = 100;
    public int saturation = 110;

    // Effects
    public boolean wavingFoliage = true;
    public int wavingStrength = 100;
    public boolean wetSurfaces = true;
    public int wetnessStrength = 100;

    public void sanitize() {
        if (shadowQuality == null) {
            shadowQuality = ShadowQuality.MEDIUM;
        }
        if (shadowFilter == null) {
            shadowFilter = ShadowFilter.PCF_3X3;
        }
        if (toneMapping == null) {
            toneMapping = ToneMappingMode.ACES;
        }
        shadowDistance = clamp(shadowDistance, 32, 128);
        shadowStrength = clamp(shadowStrength, 0, 100);
        sunWarmth = clamp(sunWarmth, 0, 150);
        blockLightWarmth = clamp(blockLightWarmth, 0, 150);
        saturation = clamp(saturation, 50, 150);
        wavingStrength = clamp(wavingStrength, 0, 200);
        wetnessStrength = clamp(wetnessStrength, 0, 150);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public enum ShadowQuality implements TextProvider {
        OFF(0, "solace.option.shadow_quality.off"),
        LOW(512, "solace.option.shadow_quality.low"),
        MEDIUM(1024, "solace.option.shadow_quality.medium"),
        HIGH(2048, "solace.option.shadow_quality.high");

        public final int resolution;
        private final String translationKey;

        ShadowQuality(int resolution, String translationKey) {
            this.resolution = resolution;
            this.translationKey = translationKey;
        }

        @Override
        public Text getLocalizedName() {
            return Text.translatable(translationKey);
        }
    }

    public enum ShadowFilter implements TextProvider {
        FAST_1TAP(0, "solace.option.shadow_filter.fast"),
        PCF_3X3(1, "solace.option.shadow_filter.pcf");

        public final int shaderMode;
        private final String translationKey;

        ShadowFilter(int shaderMode, String translationKey) {
            this.shaderMode = shaderMode;
            this.translationKey = translationKey;
        }

        @Override
        public Text getLocalizedName() {
            return Text.translatable(translationKey);
        }
    }

    public enum ToneMappingMode implements TextProvider {
        VANILLA(0, "solace.option.tone_mapping.vanilla"),
        ACES(1, "solace.option.tone_mapping.aces");

        public final int shaderMode;
        private final String translationKey;

        ToneMappingMode(int shaderMode, String translationKey) {
            this.shaderMode = shaderMode;
            this.translationKey = translationKey;
        }

        @Override
        public Text getLocalizedName() {
            return Text.translatable(translationKey);
        }
    }
}
