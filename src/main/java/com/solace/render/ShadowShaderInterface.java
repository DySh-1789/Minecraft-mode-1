package com.solace.render;

import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformFloat;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformFloat2v;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformFloat3v;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformInt;
import net.caffeinemc.mods.sodium.client.gl.shader.uniform.GlUniformMatrix4f;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ShaderBindingContext;
import org.joml.Matrix4fc;

public final class ShadowShaderInterface {
    private final GlUniformMatrix4f uniformShadowMatrix;
    private final GlUniformFloat3v uniformRegionOffset;
    private final GlUniformFloat2v uniformTexCoordShrink;
    private final GlUniformInt uniformBlockTex;
    private final GlUniformInt uniformAlphaTest;

    private final GlUniformFloat3v uniformCameraMod;
    private final GlUniformFloat uniformTime;
    private final GlUniformFloat uniformRainStrength;
    private final GlUniformFloat uniformWaveStrength;

    public ShadowShaderInterface(ShaderBindingContext context) {
        this.uniformShadowMatrix = context.bindUniform("u_ShadowMatrix", GlUniformMatrix4f::new);
        this.uniformRegionOffset = context.bindUniform("u_RegionOffset", GlUniformFloat3v::new);
        this.uniformTexCoordShrink = context.bindUniformOptional("u_TexCoordShrink", GlUniformFloat2v::new);
        this.uniformBlockTex = context.bindUniformOptional("u_BlockTex", GlUniformInt::new);
        this.uniformAlphaTest = context.bindUniformOptional("u_AlphaTest", GlUniformInt::new);

        this.uniformCameraMod = context.bindUniformOptional("u_SolaceCameraMod", GlUniformFloat3v::new);
        this.uniformTime = context.bindUniformOptional("u_SolaceTime", GlUniformFloat::new);
        this.uniformRainStrength = context.bindUniformOptional("u_SolaceRainStrength", GlUniformFloat::new);
        this.uniformWaveStrength = context.bindUniformOptional("u_SolaceWaveStrength", GlUniformFloat::new);
    }

    public void setupCommon(Matrix4fc shadowMatrix, float shrinkX, float shrinkY, SolaceUniformState state) {
        this.uniformShadowMatrix.set(shadowMatrix);
        if (this.uniformTexCoordShrink != null) {
            this.uniformTexCoordShrink.set(shrinkX, shrinkY);
        }
        if (this.uniformBlockTex != null) {
            this.uniformBlockTex.setInt(0);
        }
        if (this.uniformCameraMod != null) {
            this.uniformCameraMod.set(state.cameraMod[0], state.cameraMod[1], state.cameraMod[2]);
        }
        if (this.uniformTime != null) {
            this.uniformTime.setFloat(state.timeSeconds);
        }
        if (this.uniformRainStrength != null) {
            this.uniformRainStrength.setFloat(state.rainStrength);
        }
        if (this.uniformWaveStrength != null) {
            this.uniformWaveStrength.setFloat(state.waveStrength);
        }
    }

    public void setAlphaTest(boolean enabled) {
        if (this.uniformAlphaTest != null) {
            this.uniformAlphaTest.setInt(enabled ? 1 : 0);
        }
    }

    public void setRegionOffset(float x, float y, float z) {
        this.uniformRegionOffset.set(x, y, z);
    }
}
