package com.solace.config;

public class SolaceConfig {
    public boolean enabled = true;
    public QualityPreset preset = QualityPreset.BALANCED;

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

    // World Effects
    public boolean wavingFoliage = true;
    public int wavingStrength = 100;
    public boolean wetSurfaces = true;
    public int wetnessStrength = 100;

    // Water
    public boolean enhancedWater = true;
    public int waterWaveStrength = 100;

    // Sky, Clouds & Atmosphere
    public boolean customSky = true;
    public boolean cloudsEnabled = true;

    // Post-processing
    public boolean bloomEnabled = true;
    public int bloomStrength = 40;
    public boolean godraysEnabled = false;
    public int godraysStrength = 50;
    public boolean fxaaEnabled = true;

    public void applyPreset(QualityPreset target) {
        if (target == null || target == QualityPreset.CUSTOM) {
            return;
        }
        this.preset = target;
        switch (target) {
            case LOW -> {
                this.shadowQuality = ShadowQuality.LOW;
                this.shadowDistance = 48;
                this.shadowFilter = ShadowFilter.FAST_1TAP;
                this.shadowStrength = 55;
                this.toneMapping = ToneMappingMode.ACES;
                this.sunWarmth = 100;
                this.blockLightWarmth = 100;
                this.saturation = 108;
                this.wavingFoliage = true;
                this.wavingStrength = 80;
                this.wetSurfaces = false;
                this.wetnessStrength = 80;
                this.enhancedWater = true;
                this.waterWaveStrength = 70;
                this.customSky = true;
                this.cloudsEnabled = false;
                this.bloomEnabled = false;
                this.bloomStrength = 35;
                this.godraysEnabled = false;
                this.godraysStrength = 45;
                this.fxaaEnabled = false;
            }
            case BALANCED -> {
                this.shadowQuality = ShadowQuality.MEDIUM;
                this.shadowDistance = 64;
                this.shadowFilter = ShadowFilter.PCF_3X3;
                this.shadowStrength = 65;
                this.toneMapping = ToneMappingMode.ACES;
                this.sunWarmth = 100;
                this.blockLightWarmth = 100;
                this.saturation = 110;
                this.wavingFoliage = true;
                this.wavingStrength = 100;
                this.wetSurfaces = true;
                this.wetnessStrength = 100;
                this.enhancedWater = true;
                this.waterWaveStrength = 100;
                this.customSky = true;
                this.cloudsEnabled = true;
                this.bloomEnabled = true;
                this.bloomStrength = 40;
                this.godraysEnabled = false;
                this.godraysStrength = 50;
                this.fxaaEnabled = true;
            }
            case HIGH -> {
                this.shadowQuality = ShadowQuality.HIGH;
                this.shadowDistance = 96;
                this.shadowFilter = ShadowFilter.PCF_3X3;
                this.shadowStrength = 70;
                this.toneMapping = ToneMappingMode.ACES;
                this.sunWarmth = 105;
                this.blockLightWarmth = 105;
                this.saturation = 112;
                this.wavingFoliage = true;
                this.wavingStrength = 120;
                this.wetSurfaces = true;
                this.wetnessStrength = 115;
                this.enhancedWater = true;
                this.waterWaveStrength = 120;
                this.customSky = true;
                this.cloudsEnabled = true;
                this.bloomEnabled = true;
                this.bloomStrength = 50;
                this.godraysEnabled = true;
                this.godraysStrength = 60;
                this.fxaaEnabled = true;
            }
            default -> {
            }
        }
    }

    public QualityPreset detectPreset() {
        if (matches(QualityPreset.LOW)) return QualityPreset.LOW;
        if (matches(QualityPreset.BALANCED)) return QualityPreset.BALANCED;
        if (matches(QualityPreset.HIGH)) return QualityPreset.HIGH;
        return QualityPreset.CUSTOM;
    }

    private boolean matches(QualityPreset candidate) {
        SolaceConfig ref = new SolaceConfig();
        ref.applyPreset(candidate);
        return this.shadowQuality == ref.shadowQuality
                && this.shadowDistance == ref.shadowDistance
                && this.shadowFilter == ref.shadowFilter
                && this.shadowStrength == ref.shadowStrength
                && this.toneMapping == ref.toneMapping
                && this.sunWarmth == ref.sunWarmth
                && this.blockLightWarmth == ref.blockLightWarmth
                && this.saturation == ref.saturation
                && this.wavingFoliage == ref.wavingFoliage
                && this.wavingStrength == ref.wavingStrength
                && this.wetSurfaces == ref.wetSurfaces
                && this.wetnessStrength == ref.wetnessStrength
                && this.enhancedWater == ref.enhancedWater
                && this.waterWaveStrength == ref.waterWaveStrength
                && this.customSky == ref.customSky
                && this.cloudsEnabled == ref.cloudsEnabled
                && this.bloomEnabled == ref.bloomEnabled
                && this.bloomStrength == ref.bloomStrength
                && this.godraysEnabled == ref.godraysEnabled
                && this.godraysStrength == ref.godraysStrength
                && this.fxaaEnabled == ref.fxaaEnabled;
    }

    public void sanitize() {
        if (preset == null) preset = QualityPreset.BALANCED;
        if (shadowQuality == null) shadowQuality = ShadowQuality.MEDIUM;
        if (shadowFilter == null) shadowFilter = ShadowFilter.PCF_3X3;
        if (toneMapping == null) toneMapping = ToneMappingMode.ACES;
        shadowDistance = clamp(Math.round(shadowDistance / 16.0f) * 16, 32, 128);
        shadowStrength = clamp(shadowStrength, 0, 100);
        sunWarmth = clamp(sunWarmth, 0, 150);
        blockLightWarmth = clamp(blockLightWarmth, 0, 150);
        saturation = clamp(saturation, 50, 150);
        wavingStrength = clamp(wavingStrength, 0, 200);
        wetnessStrength = clamp(wetnessStrength, 0, 150);
        waterWaveStrength = clamp(waterWaveStrength, 0, 200);
        bloomStrength = clamp(bloomStrength, 0, 150);
        godraysStrength = clamp(godraysStrength, 0, 150);
        preset = detectPreset();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public enum QualityPreset {
        LOW("solace.option.preset.low"),
        BALANCED("solace.option.preset.balanced"),
        HIGH("solace.option.preset.high"),
        CUSTOM("solace.option.preset.custom");

        public final String translationKey;

        QualityPreset(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    public enum ShadowQuality {
        OFF(0, "solace.option.shadow_quality.off"),
        LOW(512, "solace.option.shadow_quality.low"),
        MEDIUM(1024, "solace.option.shadow_quality.medium"),
        HIGH(2048, "solace.option.shadow_quality.high");

        public final int resolution;
        public final String translationKey;

        ShadowQuality(int resolution, String translationKey) {
            this.resolution = resolution;
            this.translationKey = translationKey;
        }
    }

    public enum ShadowFilter {
        FAST_1TAP(0, "solace.option.shadow_filter.fast"),
        PCF_3X3(1, "solace.option.shadow_filter.pcf");

        public final int shaderMode;
        public final String translationKey;

        ShadowFilter(int shaderMode, String translationKey) {
            this.shaderMode = shaderMode;
            this.translationKey = translationKey;
        }
    }

    public enum ToneMappingMode {
        VANILLA(0, "solace.option.tone_mapping.vanilla"),
        ACES(1, "solace.option.tone_mapping.aces");

        public final int shaderMode;
        public final String translationKey;

        ToneMappingMode(int shaderMode, String translationKey) {
            this.shaderMode = shaderMode;
            this.translationKey = translationKey;
        }
    }
}
