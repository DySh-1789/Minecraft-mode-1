package com.solace.mixin;

import com.solace.SolaceRuntime;
import com.solace.render.FoliageFlags;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.frapi.render.AbstractBlockRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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

    @Unique
    private int solace$currentFlags;

    @Unique
    private boolean solace$plantAbove;

    @Unique
    private boolean solace$aboveHasPlantTop;

    @Unique
    private final BlockPos.Mutable solace$abovePos = new BlockPos.Mutable();

    @Inject(method = "renderModel", at = @At("HEAD"))
    private void solace$beginBlockModel(BakedModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
        if (!SolaceRuntime.isActive()) {
            this.solace$currentFlags = 0;
            this.solace$plantAbove = false;
            this.solace$aboveHasPlantTop = false;
            return;
        }
        int flags = FoliageFlags.classify(state);
        this.solace$currentFlags = flags;
        if ((flags & FoliageFlags.MAT_WAVING_PLANT) != 0 && this.level != null && pos != null) {
            this.solace$abovePos.set(pos.getX(), pos.getY() + 1, pos.getZ());
            int aboveFlags = FoliageFlags.classify(this.level.getBlockState(this.solace$abovePos));
            this.solace$plantAbove = (aboveFlags & FoliageFlags.MAT_WAVING_PLANT) != 0;
            this.solace$aboveHasPlantTop = (aboveFlags & FoliageFlags.MAT_PLANT_TOP) != 0;
        } else {
            this.solace$plantAbove = false;
            this.solace$aboveHasPlantTop = false;
        }
    }

    @Inject(method = "renderModel", at = @At("RETURN"))
    private void solace$endBlockModel(CallbackInfo ci) {
        this.solace$currentFlags = 0;
        this.solace$plantAbove = false;
        this.solace$aboveHasPlantTop = false;
    }

    @Inject(method = "bufferQuad", at = @At("HEAD"))
    private void solace$beginBufferQuad(MutableQuadViewImpl quad, float[] brightnesses, Material material, CallbackInfo ci) {
        FoliageFlags.setPendingMaterialBits(this.solace$currentFlags);
    }

    @Inject(method = "bufferQuad", at = @At("RETURN"))
    private void solace$endBufferQuad(CallbackInfo ci) {
        FoliageFlags.setPendingMaterialBits(0);
    }

    @Inject(
            method = "bufferQuad",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"
            )
    )
    private void solace$nudgePlantTopVertices(MutableQuadViewImpl quad, float[] brightnesses, Material material, CallbackInfo ci) {
        if ((this.solace$currentFlags & FoliageFlags.MAT_WAVING_PLANT) == 0) {
            return;
        }
        // For stacked non-TallPlantBlock plants (e.g., SugarCaneBlock), skip nudging so exact 1.0 wraps to 0.0,
        // matching the base of the block directly above and eliminating horizontal tearing.
        if (this.solace$plantAbove && !this.solace$aboveHasPlantTop) {
            return;
        }
        // For TallPlantBlock lower halves (upper half has MAT_PLANT_TOP -> weight 1.0), use a sub-millimeter nudge
        // so fract(worldY) stays ~0.9995 instead of wrapping to 0.0. Standalone/upper plants use 0.996f.
        float targetY = this.solace$plantAbove ? 0.9995f : 0.996f;
        float baseY = this.posOffset.y;
        for (int i = 0; i < 4; i++) {
            ChunkVertexEncoder.Vertex v = this.vertices[i];
            float localY = v.y - baseY;
            if (localY > 0.99f && localY < 1.01f) {
                v.y = baseY + targetY;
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
        return this.solace$currentFlags != 0 ? (materialBits | this.solace$currentFlags) : materialBits;
    }
}
