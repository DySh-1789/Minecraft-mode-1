package com.solace.mixin;

import com.solace.SolaceRuntime;
import com.solace.render.ShadowPassManager;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SodiumWorldRenderer.class, remap = false)
public abstract class SodiumWorldRendererMixin {
    @Shadow
    private ClientWorld level;

    @Inject(method = "drawChunkLayer", at = @At("HEAD"))
    private void solace$runShadowPass(
            RenderLayer renderLayer,
            ChunkRenderMatrices matrices,
            double x,
            double y,
            double z,
            CallbackInfo ci
    ) {
        if (!SolaceRuntime.isActive() || renderLayer != RenderLayer.getSolid()) {
            return;
        }
        SolaceRuntime.updateFrame(this.level, x, y, z);
        ShadowPassManager.renderShadowPass((SodiumWorldRenderer) (Object) this, x, y, z);
    }
}
