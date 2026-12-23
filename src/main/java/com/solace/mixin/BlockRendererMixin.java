package com.solace.mixin;

import com.solace.SolaceRuntime;
import com.solace.render.FoliageFlags;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.frapi.render.AbstractBlockRenderContext;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockRenderer.class, remap = false)
public abstract class BlockRendererMixin extends AbstractBlockRenderContext {
    @Shadow
    @Final
    private ChunkVertexEncoder.Vertex[] vertices;

    @Shadow
    @Final
    private Vector3f posOffset;

    @Inject(
            method = "bufferQuad",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"
            )
    )
    private void solace$nudgePlantTopVertices(MutableQuadViewImpl quad, float[] brightnesses, Material material, CallbackInfo ci) {
        if (!SolaceRuntime.isActive()) {
            return;
        }
        int flags = FoliageFlags.classify(this.state);
        if ((flags & FoliageFlags.MAT_WAVING_PLANT) == 0) {
            return;
        }
        // Shift exact integer top vertices slightly inward so fract(worldY) stays ~0.996 instead of wrapping to 0.0.
        float baseY = this.posOffset.y;
        for (int i = 0; i < 4; i++) {
            ChunkVertexEncoder.Vertex v = this.vertices[i];
            float localY = v.y - baseY;
            if (localY > 0.99f && localY < 1.01f) {
                v.y = baseY + 0.996f;
            }
        }
    }

    @ModifyArg(
            method = "bufferQuad",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"
            ),
            index = 1
    )
    private int solace$tagMaterialFlags(int materialBits) {
        return materialBits | FoliageFlags.classify(this.state);
    }
}
