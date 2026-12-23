package com.solace.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.solace.SolaceRuntime;
import com.solace.render.ShadowPassManager;
import com.solace.render.SolaceUniformState;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformFloat;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformFloat3v;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformInt;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformMatrix4f;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderOptions;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.DefaultShaderInterface;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ShaderBindingContext;
import org.lwjgl.opengl.GL13;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DefaultShaderInterface.class, remap = false)
public abstract class DefaultShaderInterfaceMixin {
    @Unique
    private static final int SHADOW_TEX_UNIT = 2;

    @Unique private GlUniformInt solace$uShadowMap;
    @Unique private GlUniformInt solace$uDimension;
    @Unique private GlUniformMatrix4f solace$uShadowMatrix;
    @Unique private GlUniformFloat3v solace$uLightDir;
    @Unique private GlUniformFloat3v solace$uLightColor;
    @Unique private GlUniformFloat3v solace$uAmbientColor;
    @Unique private GlUniformFloat3v solace$uCameraMod;

    @Unique private GlUniformFloat solace$uTime;
    @Unique private GlUniformFloat solace$uRainStrength;
    @Unique private GlUniformFloat solace$uDayFactor;
    @Unique private GlUniformFloat solace$uShadowVisibility;

    @Unique private GlUniformInt solace$uShadowEnabled;
    @Unique private GlUniformFloat solace$uShadowMapSize;
    @Unique private GlUniformFloat solace$uShadowDistance;
    @Unique private GlUniformInt solace$uShadowFilterMode;
    @Unique private GlUniformFloat solace$uShadowStrength;

    @Unique private GlUniformInt solace$uToneMappingMode;
    @Unique private GlUniformFloat solace$uSunWarmth;
    @Unique private GlUniformFloat solace$uBlockLightWarmth;
    @Unique private GlUniformFloat solace$uSaturation;
    @Unique private GlUniformFloat solace$uWaveStrength;
    @Unique private GlUniformFloat solace$uWetnessStrength;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void solace$bindUniforms(ShaderBindingContext context, ChunkShaderOptions options, CallbackInfo ci) {
        this.solace$uShadowMap = context.bindUniformOptional("u_SolaceShadowMap", GlUniformInt::new);
        this.solace$uDimension = context.bindUniformOptional("u_SolaceDimension", GlUniformInt::new);
        this.solace$uShadowMatrix = context.bindUniformOptional("u_SolaceShadowMatrix", GlUniformMatrix4f::new);
        this.solace$uLightDir = context.bindUniformOptional("u_SolaceLightDir", GlUniformFloat3v::new);
        this.solace$uLightColor = context.bindUniformOptional("u_SolaceLightColor", GlUniformFloat3v::new);
        this.solace$uAmbientColor = context.bindUniformOptional("u_SolaceAmbientColor", GlUniformFloat3v::new);
        this.solace$uCameraMod = context.bindUniformOptional("u_SolaceCameraMod", GlUniformFloat3v::new);

        this.solace$uTime = context.bindUniformOptional("u_SolaceTime", GlUniformFloat::new);
        this.solace$uRainStrength = context.bindUniformOptional("u_SolaceRainStrength", GlUniformFloat::new);
        this.solace$uDayFactor = context.bindUniformOptional("u_SolaceDayFactor", GlUniformFloat::new);
        this.solace$uShadowVisibility = context.bindUniformOptional("u_SolaceShadowVisibility", GlUniformFloat::new);

        this.solace$uShadowEnabled = context.bindUniformOptional("u_SolaceShadowEnabled", GlUniformInt::new);
        this.solace$uShadowMapSize = context.bindUniformOptional("u_SolaceShadowMapSize", GlUniformFloat::new);
        this.solace$uShadowDistance = context.bindUniformOptional("u_SolaceShadowDistance", GlUniformFloat::new);
        this.solace$uShadowFilterMode = context.bindUniformOptional("u_SolaceShadowFilterMode", GlUniformInt::new);
        this.solace$uShadowStrength = context.bindUniformOptional("u_SolaceShadowStrength", GlUniformFloat::new);

        this.solace$uToneMappingMode = context.bindUniformOptional("u_SolaceToneMappingMode", GlUniformInt::new);
        this.solace$uSunWarmth = context.bindUniformOptional("u_SolaceSunWarmth", GlUniformFloat::new);
        this.solace$uBlockLightWarmth = context.bindUniformOptional("u_SolaceBlockLightWarmth", GlUniformFloat::new);
        this.solace$uSaturation = context.bindUniformOptional("u_SolaceSaturation", GlUniformFloat::new);
        this.solace$uWaveStrength = context.bindUniformOptional("u_SolaceWaveStrength", GlUniformFloat::new);
        this.solace$uWetnessStrength = context.bindUniformOptional("u_SolaceWetnessStrength", GlUniformFloat::new);
    }

    @Inject(method = "setupState", at = @At("TAIL"))
    private void solace$uploadUniforms(CallbackInfo ci) {
        if (!SolaceRuntime.isActive()) {
            return;
        }

        SolaceUniformState s = SolaceRuntime.getUniforms();

        if (this.solace$uShadowMap != null) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + SHADOW_TEX_UNIT);
            GlStateManager._bindTexture(ShadowPassManager.getBoundShadowTextureId());
            this.solace$uShadowMap.setInt(SHADOW_TEX_UNIT);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        }

        if (this.solace$uDimension != null) this.solace$uDimension.setInt(s.dimensionType);
        if (this.solace$uShadowMatrix != null) this.solace$uShadowMatrix.set(s.shadowMatrix);
        if (this.solace$uLightDir != null) this.solace$uLightDir.set(s.lightDir[0], s.lightDir[1], s.lightDir[2]);
        if (this.solace$uLightColor != null) this.solace$uLightColor.set(s.lightColor[0], s.lightColor[1], s.lightColor[2]);
        if (this.solace$uAmbientColor != null) this.solace$uAmbientColor.set(s.ambientColor[0], s.ambientColor[1], s.ambientColor[2]);
        if (this.solace$uCameraMod != null) this.solace$uCameraMod.set(s.cameraMod[0], s.cameraMod[1], s.cameraMod[2]);

        if (this.solace$uTime != null) this.solace$uTime.setFloat(s.timeSeconds);
        if (this.solace$uRainStrength != null) this.solace$uRainStrength.setFloat(s.rainStrength);
        if (this.solace$uDayFactor != null) this.solace$uDayFactor.setFloat(s.dayFactor);
        if (this.solace$uShadowVisibility != null) this.solace$uShadowVisibility.setFloat(s.shadowVisibility);

        if (this.solace$uShadowEnabled != null) this.solace$uShadowEnabled.setInt(s.shadowEnabled);
        if (this.solace$uShadowMapSize != null) this.solace$uShadowMapSize.setFloat(s.shadowMapSize);
        if (this.solace$uShadowDistance != null) this.solace$uShadowDistance.setFloat(s.shadowDistance);
        if (this.solace$uShadowFilterMode != null) this.solace$uShadowFilterMode.setInt(s.shadowFilterMode);
        if (this.solace$uShadowStrength != null) this.solace$uShadowStrength.setFloat(s.shadowStrength);

        if (this.solace$uToneMappingMode != null) this.solace$uToneMappingMode.setInt(s.toneMappingMode);
        if (this.solace$uSunWarmth != null) this.solace$uSunWarmth.setFloat(s.sunWarmth);
        if (this.solace$uBlockLightWarmth != null) this.solace$uBlockLightWarmth.setFloat(s.blockLightWarmth);
        if (this.solace$uSaturation != null) this.solace$uSaturation.setFloat(s.saturation);
        if (this.solace$uWaveStrength != null) this.solace$uWaveStrength.setFloat(s.waveStrength);
        if (this.solace$uWetnessStrength != null) this.solace$uWetnessStrength.setFloat(s.wetnessStrength);
    }

    @Inject(method = "resetState", at = @At("TAIL"))
    private void solace$resetShadowBinding(CallbackInfo ci) {
        if (this.solace$uShadowMap != null) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + SHADOW_TEX_UNIT);
            GlStateManager._bindTexture(0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        }
    }
}
