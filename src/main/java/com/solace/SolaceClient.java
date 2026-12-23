package com.solace;

import com.solace.config.ConfigManager;
import com.solace.render.PostProcessManager;
import com.solace.render.ShadowPassManager;
import com.solace.render.SkyPassManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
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
            LOGGER.info("Solace v0.2.1 initialized (preset={}, shadow={}px, distance={} blocks, water={}, sky={}, bloom={}, godrays={}, fxaa={})",
                    ConfigManager.get().preset,
                    ConfigManager.get().shadowQuality.resolution,
                    ConfigManager.get().shadowDistance,
                    ConfigManager.get().enhancedWater,
                    ConfigManager.get().customSky,
                    ConfigManager.get().bloomEnabled,
                    ConfigManager.get().godraysEnabled,
                    ConfigManager.get().fxaaEnabled);
        }

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(SolaceClient::cleanupRenderers));

        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public Identifier getFabricId() {
                        return Identifier.of(MOD_ID, "renderer_cleanup");
                    }

                    @Override
                    public void reload(ResourceManager manager) {
                        MinecraftClient client = MinecraftClient.getInstance();
                        if (client != null) {
                            client.execute(SolaceClient::cleanupRenderers);
                        }
                    }
                });
    }

    public static void cleanupRenderers() {
        ShadowPassManager.cleanup();
        SkyPassManager.cleanup();
        PostProcessManager.cleanup();
    }
}
