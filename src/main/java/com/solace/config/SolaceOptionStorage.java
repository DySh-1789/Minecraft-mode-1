package com.solace.config;

import com.solace.render.ShadowPassManager;
import net.caffeinemc.mods.sodium.client.gui.options.storage.OptionStorage;

public class SolaceOptionStorage implements OptionStorage<SolaceConfig> {
    private static final SolaceOptionStorage INSTANCE = new SolaceOptionStorage();

    private SolaceOptionStorage() {
    }

    public static SolaceOptionStorage instance() {
        return INSTANCE;
    }

    @Override
    public SolaceConfig getData() {
        return ConfigManager.get();
    }

    @Override
    public void save() {
        ConfigManager.save();
        ShadowPassManager.markDirty();
    }
}
