package com.solace.config;

import com.google.common.collect.ImmutableList;
import com.solace.SolaceRuntime;
import net.caffeinemc.mods.sodium.client.gui.options.OptionFlag;
import net.caffeinemc.mods.sodium.client.gui.options.OptionGroup;
import net.caffeinemc.mods.sodium.client.gui.options.OptionImpact;
import net.caffeinemc.mods.sodium.client.gui.options.OptionImpl;
import net.caffeinemc.mods.sodium.client.gui.options.OptionPage;
import net.caffeinemc.mods.sodium.client.gui.options.control.ControlValueFormatter;
import net.caffeinemc.mods.sodium.client.gui.options.control.CyclingControl;
import net.caffeinemc.mods.sodium.client.gui.options.control.SliderControl;
import net.caffeinemc.mods.sodium.client.gui.options.control.TickBoxControl;
import net.minecraft.text.Text;

public final class SolaceSodiumPage {
    private SolaceSodiumPage() {
    }

    public static OptionPage create() {
        SolaceOptionStorage storage = SolaceOptionStorage.instance();
        boolean irisLoaded = SolaceRuntime.isIrisDetected();

        OptionGroup generalGroup = OptionGroup.createBuilder()
                .add(OptionImpl.createBuilder(boolean.class, storage)
                        .setName(Text.translatable("solace.option.enabled"))
                        .setTooltip(Text.translatable(irisLoaded
                                ? "solace.option.enabled.iris_warning"
                                : "solace.option.enabled.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((cfg, val) -> cfg.enabled = val, cfg -> cfg.enabled)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(() -> !irisLoaded)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(SolaceConfig.ToneMappingMode.class, storage)
                        .setName(Text.translatable("solace.option.tone_mapping"))
                        .setTooltip(Text.translatable("solace.option.tone_mapping.tooltip"))
                        .setControl(opt -> new CyclingControl<>(opt, SolaceConfig.ToneMappingMode.class))
                        .setBinding((cfg, val) -> cfg.toneMapping = val, cfg -> cfg.toneMapping)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .build();

        OptionGroup shadowGroup = OptionGroup.createBuilder()
                .add(OptionImpl.createBuilder(SolaceConfig.ShadowQuality.class, storage)
                        .setName(Text.translatable("solace.option.shadow_quality"))
                        .setTooltip(Text.translatable("solace.option.shadow_quality.tooltip"))
                        .setControl(opt -> new CyclingControl<>(opt, SolaceConfig.ShadowQuality.class))
                        .setBinding((cfg, val) -> cfg.shadowQuality = val, cfg -> cfg.shadowQuality)
                        .setImpact(OptionImpact.HIGH)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.shadow_distance"))
                        .setTooltip(Text.translatable("solace.option.shadow_distance.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 32, 128, 16,
                                val -> Text.translatable("solace.format.blocks", val)))
                        .setBinding((cfg, val) -> cfg.shadowDistance = val, cfg -> cfg.shadowDistance)
                        .setImpact(OptionImpact.MEDIUM)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(SolaceConfig.ShadowFilter.class, storage)
                        .setName(Text.translatable("solace.option.shadow_filter"))
                        .setTooltip(Text.translatable("solace.option.shadow_filter.tooltip"))
                        .setControl(opt -> new CyclingControl<>(opt, SolaceConfig.ShadowFilter.class))
                        .setBinding((cfg, val) -> cfg.shadowFilter = val, cfg -> cfg.shadowFilter)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.shadow_strength"))
                        .setTooltip(Text.translatable("solace.option.shadow_strength.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 100, 5, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.shadowStrength = val, cfg -> cfg.shadowStrength)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .build();

        OptionGroup lightingGroup = OptionGroup.createBuilder()
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.sun_warmth"))
                        .setTooltip(Text.translatable("solace.option.sun_warmth.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 150, 5, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.sunWarmth = val, cfg -> cfg.sunWarmth)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.block_light_warmth"))
                        .setTooltip(Text.translatable("solace.option.block_light_warmth.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 150, 5, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.blockLightWarmth = val, cfg -> cfg.blockLightWarmth)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.saturation"))
                        .setTooltip(Text.translatable("solace.option.saturation.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 50, 150, 5, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.saturation = val, cfg -> cfg.saturation)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .build();

        OptionGroup effectsGroup = OptionGroup.createBuilder()
                .add(OptionImpl.createBuilder(boolean.class, storage)
                        .setName(Text.translatable("solace.option.waving_foliage"))
                        .setTooltip(Text.translatable("solace.option.waving_foliage.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((cfg, val) -> cfg.wavingFoliage = val, cfg -> cfg.wavingFoliage)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.waving_strength"))
                        .setTooltip(Text.translatable("solace.option.waving_strength.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 200, 10, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.wavingStrength = val, cfg -> cfg.wavingStrength)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, storage)
                        .setName(Text.translatable("solace.option.wet_surfaces"))
                        .setTooltip(Text.translatable("solace.option.wet_surfaces.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((cfg, val) -> cfg.wetSurfaces = val, cfg -> cfg.wetSurfaces)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .add(OptionImpl.createBuilder(int.class, storage)
                        .setName(Text.translatable("solace.option.wetness_strength"))
                        .setTooltip(Text.translatable("solace.option.wetness_strength.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 150, 5, ControlValueFormatter.percentage()))
                        .setBinding((cfg, val) -> cfg.wetnessStrength = val, cfg -> cfg.wetnessStrength)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(() -> !irisLoaded)
                        .build())
                .build();

        return new OptionPage(
                Text.translatable("solace.options.page"),
                ImmutableList.of(generalGroup, shadowGroup, lightingGroup, effectsGroup)
        );
    }
}
