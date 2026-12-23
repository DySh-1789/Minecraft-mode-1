package com.solace.mixin;

import com.solace.SolaceClient;
import com.solace.SolaceRuntime;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
import net.minecraft.util.Identifier;
import org.apache.commons.io.IOUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@Mixin(value = ShaderLoader.class, remap = false)
public abstract class ShaderLoaderMixin {
    @Unique
    private static final String SOLACE_VERT_PATH = "/assets/solace/shaders/blocks/block_layer_opaque.vsh";
    @Unique
    private static final String SOLACE_FRAG_PATH = "/assets/solace/shaders/blocks/block_layer_opaque.fsh";

    @Inject(method = "getShaderSource", at = @At("HEAD"), cancellable = true)
    private static void solace$overrideChunkShaders(Identifier name, CallbackInfoReturnable<String> cir) {
        if (!SolaceRuntime.isActive() || !"sodium".equals(name.getNamespace())) {
            return;
        }

        String path = name.getPath();
        String overrideResource = null;
        if ("blocks/block_layer_opaque.vsh".equals(path)) {
            overrideResource = SOLACE_VERT_PATH;
        } else if ("blocks/block_layer_opaque.fsh".equals(path)) {
            overrideResource = SOLACE_FRAG_PATH;
        }

        if (overrideResource == null) {
            return;
        }

        try (InputStream stream = SolaceClient.class.getResourceAsStream(overrideResource)) {
            if (stream != null) {
                cir.setReturnValue(IOUtils.toString(stream, StandardCharsets.UTF_8));
            } else {
                SolaceClient.LOGGER.warn("Solace shader resource missing: {}", overrideResource);
            }
        } catch (IOException e) {
            SolaceClient.LOGGER.error("Failed to read Solace shader resource: {}", overrideResource, e);
        }
    }
}
