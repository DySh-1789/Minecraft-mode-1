package com.solace;

import com.solace.config.ConfigManager;
import com.solace.render.ShadowPassManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SolaceClient implements ClientModInitializer {
    public static final String MOD_ID = "solace";
    public static final Logger LOGGER = LoggerFactory.getLogger("Solace");

    @Override
    public void onInitializeClient() {
        ConfigManager.load();

        if (FabricLoader.getInstance().isModLoaded("iris")) {
            SolaceRuntime.setIrisDetected(true);
            LOGGER.warn("Iris detected! Solace shaders are automatically disabled to avoid rendering conflicts.");
        } else {
            LOGGER.info("Solace initialized (shadow={}px, distance={} blocks, filter={}, tonemap={})",
                    ConfigManager.get().shadowQuality.resolution,
                    ConfigManager.get().shadowDistance,
                    ConfigManager.get().shadowFilter,
                    ConfigManager.get().toneMapping);
        }

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(ShadowPassManager::cleanup));
    }
}
