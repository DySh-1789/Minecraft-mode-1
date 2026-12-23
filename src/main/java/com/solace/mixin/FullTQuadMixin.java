package com.solace.mixin;

import com.solace.render.FoliageFlags;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.quad.FullTQuad;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

@Mixin(value = FullTQuad.class, remap = false)
public abstract class FullTQuadMixin {
    @Unique
    private int solace$extraMaterialBits;

    @Inject(method = "fromVertices", at = @At("RETURN"))
    private static void solace$captureMaterialBits(
            ChunkVertexEncoder.Vertex[] vertices,
            ModelQuadFacing facing,
            int packedNormal,
            CallbackInfoReturnable<FullTQuad> cir
    ) {
        FullTQuad quad = cir.getReturnValue();
        if (quad != null) {
            int bits = FoliageFlags.getPendingMaterialBits();
            if (bits != 0) {
                ((FullTQuadMixin) (Object) quad).solace$extraMaterialBits = bits;
            }
        }
    }

    @Inject(method = "splittingCopy", at = @At("RETURN"))
    private static void solace$copyMaterialBits(FullTQuad original, CallbackInfoReturnable<FullTQuad> cir) {
        FullTQuad copy = cir.getReturnValue();
        if (copy != null && original != null) {
            ((FullTQuadMixin) (Object) copy).solace$extraMaterialBits =
                    ((FullTQuadMixin) (Object) original).solace$extraMaterialBits;
        }
    }

    @Inject(method = "writeToBuffer", at = @At("HEAD"))
    private void solace$beginSplitWrite(ChunkMeshBufferBuilder builder, ByteBuffer buffer, CallbackInfo ci) {
        FoliageFlags.setActiveSplitWriteBits(this.solace$extraMaterialBits);
    }

    @Inject(method = "writeToBuffer", at = @At("RETURN"))
    private void solace$endSplitWrite(ChunkMeshBufferBuilder builder, ByteBuffer buffer, CallbackInfo ci) {
        FoliageFlags.setActiveSplitWriteBits(0);
    }
}
