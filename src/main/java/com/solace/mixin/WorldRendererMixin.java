package com.solace.mixin;

import com.solace.SolaceRuntime;
import com.solace.config.ConfigManager;
import com.solace.render.PostProcessManager;
import com.solace.render.SkyPassManager;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Shadow
    @Nullable
    private ClientWorld world;

    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
    private void solace$renderCustomSky(
            Matrix4f matrix4f,
            Matrix4f projectionMatrix,
            float tickDelta,
            Camera camera,
            boolean thickFog,
            Runnable fogCallback,
            CallbackInfo ci
    ) {
        if (!SolaceRuntime.isActive() || !ConfigManager.get().customSky || thickFog) {
            return;
        }
        CameraSubmersionType submersion = camera.getSubmersionType();
        if (submersion == CameraSubmersionType.LAVA
                || submersion == CameraSubmersionType.POWDER_SNOW
                || SolaceRuntime.hasBlindnessOrDarkness(camera)) {
            return;
        }
        Vec3d camPos = camera.getPos();
        SolaceRuntime.updateFrame(this.world, camPos.x, camPos.y, camPos.z);
        if (SolaceRuntime.getUniforms().dimensionType == 1 || SkyPassManager.hasFailed()) {
            return;
        }
        if (fogCallback != null) {
            fogCallback.run();
        }
        if (SkyPassManager.renderSky(matrix4f, projectionMatrix)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void solace$suppressVanillaClouds(
            MatrixStack matrices,
            Matrix4f matrix4f,
            Matrix4f matrix4f2,
            float tickDelta,
            double cameraX,
            double cameraY,
            double cameraZ,
            CallbackInfo ci
    ) {
        if (!SolaceRuntime.isActive()
                || !ConfigManager.get().customSky
                || !ConfigManager.get().cloudsEnabled
                || SkyPassManager.hasFailed()) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.getCamera() : null;
        if (camera != null) {
            CameraSubmersionType sub = camera.getSubmersionType();
            if (sub == CameraSubmersionType.LAVA
                    || sub == CameraSubmersionType.POWDER_SNOW
                    || SolaceRuntime.hasBlindnessOrDarkness(camera)) {
                return;
            }
        }
        ci.cancel();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void solace$runPostProcessing(
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightmapTextureManager lightmapTextureManager,
            Matrix4f positionMatrix,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (!SolaceRuntime.isActive()) {
            return;
        }
        Vec3d camPos = camera.getPos();
        SolaceRuntime.updateFrame(this.world, camPos.x, camPos.y, camPos.z);
        CameraSubmersionType sub = camera.getSubmersionType();
        boolean thickFog = this.world != null
                && this.world.getDimensionEffects().useThickFog(MathHelper.floor(camPos.x), MathHelper.floor(camPos.z));
        boolean allowGodrays = sub != CameraSubmersionType.LAVA
                && sub != CameraSubmersionType.POWDER_SNOW
                && !SolaceRuntime.hasBlindnessOrDarkness(camera)
                && !thickFog;
        PostProcessManager.apply(positionMatrix, projectionMatrix, allowGodrays);
    }
}
