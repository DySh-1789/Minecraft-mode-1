package com.solace.config;

import com.solace.SolaceClient;
import com.solace.SolaceRuntime;
import com.solace.render.ShadowPassManager;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.ControlValueFormatter;
import net.caffeinemc.mods.sodium.api.config.option.OptionFlag;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class SolaceConfigEntryPoint implements ConfigEntryPoint {
    private static SolaceConfig.QualityPreset pendingPreset = null;
    private static boolean nonPresetChangedThisApply = false;
    private static int lastSavedShadowRes = -1;
    private static boolean lastSavedEnabled = true;

    private static final StorageEventHandler STORAGE_HANDLER = () -> {
        SolaceConfig cfg = ConfigManager.get();
        boolean appliedPreset = false;
        if (pendingPreset != null && !nonPresetChangedThisApply) {
            cfg.applyPreset(pendingPreset);
            appliedPreset = true;
        }
        pendingPreset = null;
        nonPresetChangedThisApply = false;

        SolaceConfig.QualityPreset prevPreset = cfg.preset;
        ConfigManager.save();

        int newShadowRes = cfg.shadowQuality.resolution;
        if (newShadowRes != lastSavedShadowRes) {
            lastSavedShadowRes = newShadowRes;
            ShadowPassManager.markDirty();
        }

        if (cfg.enabled != lastSavedEnabled) {
            lastSavedEnabled = cfg.enabled;
            if (!cfg.enabled) {
                SolaceClient.cleanupRenderers();
            }
        }

        if ((appliedPreset || cfg.preset != prevPreset)
                && net.caffeinemc.mods.sodium.client.config.ConfigManager.CONFIG != null) {
            net.caffeinemc.mods.sodium.client.config.ConfigManager.CONFIG.resetAllOptionsFromBindings();
        }
    };

    private static void markNonPresetEdited() {
        nonPresetChangedThisApply = true;
    }

    private static Identifier id(String path) {
        return Identifier.of(SolaceClient.MOD_ID, path);
    }

    private static ControlValueFormatter percent() {
        return val -> Text.literal(val + "%");
    }

    private static ControlValueFormatter blocks() {
        return val -> Text.translatable("solace.format.blocks", val);
    }

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        boolean irisLoaded = SolaceRuntime.isIrisDetected();
        SolaceConfig initial = ConfigManager.get();
        lastSavedShadowRes = initial.shadowQuality.resolution;
        lastSavedEnabled = initial.enabled;
        pendingPreset = null;
        nonPresetChangedThisApply = false;

        var generalGroup = builder.createOptionGroup()
                .addOption(builder.createBooleanOption(id("enabled"))
                        .setName(Text.translatable("solace.option.enabled"))
                        .setTooltip(Text.translatable(irisLoaded
                                ? "solace.option.enabled.iris_warning"
                                : "solace.option.enabled.tooltip"))
                        .setBinding(val -> ConfigManager.get().enabled = val, () -> ConfigManager.get().enabled)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(!irisLoaded)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createEnumOption(id("preset"), SolaceConfig.QualityPreset.class)
                        .setName(Text.translatable("solace.option.preset"))
                        .setTooltip(Text.translatable("solace.option.preset.tooltip"))
                        .setElementNameProvider(e -> Text.translatable(e.translationKey))
                        .setBinding(val -> {
                            if (val != null && val != SolaceConfig.QualityPreset.CUSTOM) {
                                pendingPreset = val;
                            } else {
                                ConfigManager.get().preset = SolaceConfig.QualityPreset.CUSTOM;
                            }
                        }, () -> ConfigManager.get().preset)
                        .setDefaultValue(SolaceConfig.QualityPreset.BALANCED)
                        .setImpact(OptionImpact.VARIES)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createEnumOption(id("tone_mapping"), SolaceConfig.ToneMappingMode.class)
                        .setName(Text.translatable("solace.option.tone_mapping"))
                        .setTooltip(Text.translatable("solace.option.tone_mapping.tooltip"))
                        .setElementNameProvider(e -> Text.translatable(e.translationKey))
                        .setBinding(val -> {
                            ConfigManager.get().toneMapping = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().toneMapping)
                        .setDefaultValue(SolaceConfig.ToneMappingMode.ACES)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER));

        var shadowGroup = builder.createOptionGroup()
                .setName(Text.translatable("solace.group.shadows"))
                .addOption(builder.createEnumOption(id("shadow_quality"), SolaceConfig.ShadowQuality.class)
                        .setName(Text.translatable("solace.option.shadow_quality"))
                        .setTooltip(Text.translatable("solace.option.shadow_quality.tooltip"))
                        .setElementNameProvider(e -> Text.translatable(e.translationKey))
                        .setBinding(val -> {
                            ConfigManager.get().shadowQuality = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().shadowQuality)
                        .setDefaultValue(SolaceConfig.ShadowQuality.MEDIUM)
                        .setImpact(OptionImpact.HIGH)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("shadow_distance"))
                        .setName(Text.translatable("solace.option.shadow_distance"))
                        .setTooltip(Text.translatable("solace.option.shadow_distance.tooltip"))
                        .setRange(32, 128, 16)
                        .setValueFormatter(blocks())
                        .setBinding(val -> {
                            ConfigManager.get().shadowDistance = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().shadowDistance)
                        .setDefaultValue(64)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createEnumOption(id("shadow_filter"), SolaceConfig.ShadowFilter.class)
                        .setName(Text.translatable("solace.option.shadow_filter"))
                        .setTooltip(Text.translatable("solace.option.shadow_filter.tooltip"))
                        .setElementNameProvider(e -> Text.translatable(e.translationKey))
                        .setBinding(val -> {
                            ConfigManager.get().shadowFilter = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().shadowFilter)
                        .setDefaultValue(SolaceConfig.ShadowFilter.PCF_3X3)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("shadow_strength"))
                        .setName(Text.translatable("solace.option.shadow_strength"))
                        .setTooltip(Text.translatable("solace.option.shadow_strength.tooltip"))
                        .setRange(0, 100, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().shadowStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().shadowStrength)
                        .setDefaultValue(65)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER));

        var lightingGroup = builder.createOptionGroup()
                .setName(Text.translatable("solace.group.lighting"))
                .addOption(builder.createIntegerOption(id("sun_warmth"))
                        .setName(Text.translatable("solace.option.sun_warmth"))
                        .setTooltip(Text.translatable("solace.option.sun_warmth.tooltip"))
                        .setRange(0, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().sunWarmth = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().sunWarmth)
                        .setDefaultValue(100)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("block_light_warmth"))
                        .setName(Text.translatable("solace.option.block_light_warmth"))
                        .setTooltip(Text.translatable("solace.option.block_light_warmth.tooltip"))
                        .setRange(0, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().blockLightWarmth = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().blockLightWarmth)
                        .setDefaultValue(100)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("saturation"))
                        .setName(Text.translatable("solace.option.saturation"))
                        .setTooltip(Text.translatable("solace.option.saturation.tooltip"))
                        .setRange(50, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().saturation = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().saturation)
                        .setDefaultValue(110)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER));

        var worldGroup = builder.createOptionGroup()
                .setName(Text.translatable("solace.group.world"))
                .addOption(builder.createBooleanOption(id("enhanced_water"))
                        .setName(Text.translatable("solace.option.enhanced_water"))
                        .setTooltip(Text.translatable("solace.option.enhanced_water.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().enhancedWater = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().enhancedWater)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("water_wave_strength"))
                        .setName(Text.translatable("solace.option.water_wave_strength"))
                        .setTooltip(Text.translatable("solace.option.water_wave_strength.tooltip"))
                        .setRange(0, 200, 10)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().waterWaveStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().waterWaveStrength)
                        .setDefaultValue(100)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("custom_sky"))
                        .setName(Text.translatable("solace.option.custom_sky"))
                        .setTooltip(Text.translatable("solace.option.custom_sky.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().customSky = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().customSky)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("clouds_enabled"))
                        .setName(Text.translatable("solace.option.clouds_enabled"))
                        .setTooltip(Text.translatable("solace.option.clouds_enabled.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().cloudsEnabled = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().cloudsEnabled)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("waving_foliage"))
                        .setName(Text.translatable("solace.option.waving_foliage"))
                        .setTooltip(Text.translatable("solace.option.waving_foliage.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().wavingFoliage = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().wavingFoliage)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("waving_strength"))
                        .setName(Text.translatable("solace.option.waving_strength"))
                        .setTooltip(Text.translatable("solace.option.waving_strength.tooltip"))
                        .setRange(0, 200, 10)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().wavingStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().wavingStrength)
                        .setDefaultValue(100)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("wet_surfaces"))
                        .setName(Text.translatable("solace.option.wet_surfaces"))
                        .setTooltip(Text.translatable("solace.option.wet_surfaces.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().wetSurfaces = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().wetSurfaces)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("wetness_strength"))
                        .setName(Text.translatable("solace.option.wetness_strength"))
                        .setTooltip(Text.translatable("solace.option.wetness_strength.tooltip"))
                        .setRange(0, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().wetnessStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().wetnessStrength)
                        .setDefaultValue(100)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER));

        var postGroup = builder.createOptionGroup()
                .setName(Text.translatable("solace.group.post"))
                .addOption(builder.createBooleanOption(id("bloom_enabled"))
                        .setName(Text.translatable("solace.option.bloom_enabled"))
                        .setTooltip(Text.translatable("solace.option.bloom_enabled.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().bloomEnabled = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().bloomEnabled)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("bloom_strength"))
                        .setName(Text.translatable("solace.option.bloom_strength"))
                        .setTooltip(Text.translatable("solace.option.bloom_strength.tooltip"))
                        .setRange(0, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().bloomStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().bloomStrength)
                        .setDefaultValue(40)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("godrays_enabled"))
                        .setName(Text.translatable("solace.option.godrays_enabled"))
                        .setTooltip(Text.translatable("solace.option.godrays_enabled.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().godraysEnabled = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().godraysEnabled)
                        .setDefaultValue(false)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createIntegerOption(id("godrays_strength"))
                        .setName(Text.translatable("solace.option.godrays_strength"))
                        .setTooltip(Text.translatable("solace.option.godrays_strength.tooltip"))
                        .setRange(0, 150, 5)
                        .setValueFormatter(percent())
                        .setBinding(val -> {
                            ConfigManager.get().godraysStrength = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().godraysStrength)
                        .setDefaultValue(50)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER))
                .addOption(builder.createBooleanOption(id("fxaa_enabled"))
                        .setName(Text.translatable("solace.option.fxaa_enabled"))
                        .setTooltip(Text.translatable("solace.option.fxaa_enabled.tooltip"))
                        .setBinding(val -> {
                            ConfigManager.get().fxaaEnabled = val;
                            markNonPresetEdited();
                        }, () -> ConfigManager.get().fxaaEnabled)
                        .setDefaultValue(true)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!irisLoaded)
                        .setStorageHandler(STORAGE_HANDLER));

        builder.registerOwnModOptions()
                .setColorTheme(builder.createColorTheme().setFullThemeRGB(0xF5A623, 0xFFE082, 0x8C5E14))
                .addPage(builder.createOptionPage()
                        .setName(Text.translatable("solace.page.general"))
                        .addOptionGroup(generalGroup)
                        .addOptionGroup(shadowGroup)
                        .addOptionGroup(lightingGroup))
                .addPage(builder.createOptionPage()
                        .setName(Text.translatable("solace.page.effects"))
                        .addOptionGroup(worldGroup)
                        .addOptionGroup(postGroup));
    }
}
