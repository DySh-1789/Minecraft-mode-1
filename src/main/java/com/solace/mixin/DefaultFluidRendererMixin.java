package com.solace.mixin;

import com.solace.SolaceRuntime;
import com.solace.render.FoliageFlags;
import net.caffeinemc.mods.sodium.client.model.color.ColorProvider;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.ChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.block.BlockState;
import net.minecraft.client.texture.Sprite;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DefaultFluidRenderer.class, remap = false)
public abstract class DefaultFluidRendererMixin {
    @Unique
    private boolean solace$isWater;

    @Unique
    private int solace$currentFluidBits;

    @Inject(method = "render", at = @At("HEAD"))
    private void solace$beginFluid(
            LevelSlice level,
            BlockState blockState,
            FluidState fluidState,
            BlockPos blockPos,
            BlockPos offset,
            TranslucentGeometryCollector collector,
            ChunkModelBuilder meshBuilder,
            Material material,
            ColorProvider<FluidState> colorProvider,
            Sprite[] sprites,
            CallbackInfo ci
    ) {
        this.solace$isWater = SolaceRuntime.isActive() && fluidState != null && fluidState.isIn(FluidTags.WATER);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void solace$endFluid(CallbackInfo ci) {
        this.solace$isWater = false;
        this.solace$currentFluidBits = 0;
    }

    @Inject(method = "writeQuad", at = @At("HEAD"))
    private void solace$beginWaterQuad(
            ChunkModelBuilder builder,
            TranslucentGeometryCollector collector,
            Material material,
            BlockPos offset,
            ModelQuadView quad,
            ModelQuadFacing facing,
            boolean flip,
            CallbackInfo ci
    ) {
        int bits = 0;
        if (this.solace$isWater) {
            bits = FoliageFlags.MAT_WATER;
            if (facing == ModelQuadFacing.POS_Y) {
                bits |= FoliageFlags.MAT_PLANT_TOP;
            }
        }
        this.solace$currentFluidBits = bits;
        FoliageFlags.setPendingMaterialBits(bits);
    }

    @Inject(method = "writeQuad", at = @At("RETURN"))
    private void solace$endWaterQuad(CallbackInfo ci) {
        this.solace$currentFluidBits = 0;
        FoliageFlags.setPendingMaterialBits(0);
    }

    @Redirect(
            method = "writeQuad",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material;)V"
            )
    )
    private void solace$tagWaterMaterial(
            ChunkMeshBufferBuilder builder,
            ChunkVertexEncoder.Vertex[] vertices,
            Material material
    ) {
        if (this.solace$currentFluidBits != 0) {
            builder.push(vertices, material.bits() | this.solace$currentFluidBits);
        } else {
            builder.push(vertices, material);
        }
    }
}
