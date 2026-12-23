package com.solace.mixin;

import com.solace.render.FoliageFlags;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = ChunkMeshBufferBuilder.class, remap = false)
public abstract class ChunkMeshBufferBuilderMixin {
    @ModifyArg(
            method = "writeExternal",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder;write(JI[Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)J"
            ),
            index = 1
    )
    private int solace$preserveSplitMaterialBits(int materialBits) {
        int extra = FoliageFlags.getActiveSplitWriteBits();
        return extra != 0 ? (materialBits | extra) : materialBits;
    }
}
