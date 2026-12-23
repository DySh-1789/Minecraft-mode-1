package com.solace.mixin;

import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.gl.tessellation.GlTessellation;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.SharedQuadIndexBuffer;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
public interface DefaultChunkRendererAccessor {
    @Accessor("sharedIndexBuffer")
    SharedQuadIndexBuffer solace$getSharedIndexBuffer();

    @Invoker("prepareTessellation")
    GlTessellation solace$prepareTessellation(CommandList commandList, RenderRegion.DeviceResources resources);
}
