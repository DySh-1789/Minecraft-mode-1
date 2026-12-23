package com.solace.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.solace.SolaceClient;
import com.solace.SolaceRuntime;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class PostProcessManager {
    private static int extractProgram = 0;
    private static int blurProgram = 0;
    private static int godraysProgram = 0;
    private static int compositeProgram = 0;
    private static boolean failed = false;

    private static int uExtractColor = -1;
    private static int uBlurColor = -1;
    private static int uBlurDir = -1;
    private static int uRayDepth = -1;
    private static int uRayLightPos = -1;
    private static int uRayColor = -1;
    private static int uRayIntensity = -1;

    private static int uCompScene = -1;
    private static int uCompBloomHalf = -1;
    private static int uCompBloomQuarter = -1;
    private static int uCompGodrays = -1;
    private static int uCompInvRes = -1;
    private static int uCompBloomEnabled = -1;
    private static int uCompBloomStrength = -1;
    private static int uCompGodraysEnabled = -1;
    private static int uCompFxaaEnabled = -1;

    private static final GlProgramHelper.ColorTarget SCENE_COPY = new GlProgramHelper.ColorTarget();
    private static final GlProgramHelper.ColorTarget BLOOM_HALF_A = new GlProgramHelper.ColorTarget();
    private static final GlProgramHelper.ColorTarget BLOOM_HALF_B = new GlProgramHelper.ColorTarget();
    private static final GlProgramHelper.ColorTarget BLOOM_QUARTER_A = new GlProgramHelper.ColorTarget();
    private static final GlProgramHelper.ColorTarget BLOOM_QUARTER_B = new GlProgramHelper.ColorTarget();
    private static final GlProgramHelper.ColorTarget GODRAYS_HALF = new GlProgramHelper.ColorTarget();

    private static final Matrix4f TMP_ROT_VIEW = new Matrix4f();
    private static final Matrix4f TMP_ROT_VP = new Matrix4f();
    private static final Vector4f TMP_CLIP = new Vector4f();
    private static final int[] SAVED_VIEWPORT = new int[4];

    private PostProcessManager() {
    }

    public static void apply(Matrix4fc positionMatrix, Matrix4fc projectionMatrix) {
        apply(positionMatrix, projectionMatrix, true);
    }

    public static void apply(Matrix4fc positionMatrix, Matrix4fc projectionMatrix, boolean allowGodrays) {
        SolaceUniformState s = SolaceRuntime.getUniforms();
        if (!SolaceRuntime.isActive() || failed) {
            return;
        }
        boolean doBloom = s.bloomEnabled != 0 && s.bloomStrength > 0.001f;
        boolean doRays = allowGodrays && s.godraysEnabled != 0 && s.godraysStrength > 0.001f && s.dimensionType == 0;
        boolean doFxaa = s.fxaaEnabled != 0;

        if (!doBloom) {
            deleteBloomTargets();
        }
        if (!doRays) {
            GODRAYS_HALF.delete();
        }
        if (!doBloom && !doRays && !doFxaa) {
            SCENE_COPY.delete();
            return;
        }

        Framebuffer mainFb = MinecraftClient.getInstance().getFramebuffer();
        int width = mainFb.textureWidth;
        int height = mainFb.textureHeight;
        if (width <= 0 || height <= 0 || mainFb.fbo <= 0) {
            return;
        }

        if (!ensurePrograms()) {
            return;
        }

        GL11.glGetIntegerv(GL11.GL_VIEWPORT, SAVED_VIEWPORT);
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        try {
            int halfW = Math.max(1, width / 2);
            int halfH = Math.max(1, height / 2);
            int quarterW = Math.max(1, width / 4);
            int quarterH = Math.max(1, height / 4);

            SCENE_COPY.ensure(width, height);
            if (doBloom) {
                BLOOM_HALF_A.ensure(halfW, halfH);
                BLOOM_HALF_B.ensure(halfW, halfH);
                BLOOM_QUARTER_A.ensure(quarterW, quarterH);
                BLOOM_QUARTER_B.ensure(quarterW, quarterH);
            }
            if (doRays) {
                GODRAYS_HALF.ensure(halfW, halfH);
            }

            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindVertexArray(GlProgramHelper.ensureEmptyVao());

            // Copy world color attachment so we never sample and write the same texture simultaneously.
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainFb.fbo);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, SCENE_COPY.fbo);
            GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            if (doBloom) {
                // Bright-pass into half-res A
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, BLOOM_HALF_A.fbo);
                GL11.glViewport(0, 0, halfW, halfH);
                GL20.glUseProgram(extractProgram);
                bindTex(0, SCENE_COPY.tex, uExtractColor);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

                // Half-res separable blur (A -> B -> A)
                GL20.glUseProgram(blurProgram);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, BLOOM_HALF_B.fbo);
                bindTex(0, BLOOM_HALF_A.tex, uBlurColor);
                if (uBlurDir >= 0) GL20.glUniform2f(uBlurDir, 1.0f / halfW, 0.0f);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, BLOOM_HALF_A.fbo);
                bindTex(0, BLOOM_HALF_B.tex, uBlurColor);
                if (uBlurDir >= 0) GL20.glUniform2f(uBlurDir, 0.0f, 1.0f / halfH);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

                // Quarter-res separable blur (half A -> quarter A -> quarter B)
                GL11.glViewport(0, 0, quarterW, quarterH);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, BLOOM_QUARTER_A.fbo);
                bindTex(0, BLOOM_HALF_A.tex, uBlurColor);
                if (uBlurDir >= 0) GL20.glUniform2f(uBlurDir, 1.0f / halfW, 0.0f);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, BLOOM_QUARTER_B.fbo);
                bindTex(0, BLOOM_QUARTER_A.tex, uBlurColor);
                if (uBlurDir >= 0) GL20.glUniform2f(uBlurDir, 0.0f, 1.0f / quarterH);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            }

            boolean raysActiveThisFrame = false;
            if (doRays) {
                int depthTex = mainFb.getDepthAttachment();
                if (depthTex > 0) {
                    TMP_ROT_VIEW.set(positionMatrix);
                    TMP_ROT_VIEW.m30(0.0f);
                    TMP_ROT_VIEW.m31(0.0f);
                    TMP_ROT_VIEW.m32(0.0f);
                    TMP_ROT_VP.set(projectionMatrix).mul(TMP_ROT_VIEW);

                    TMP_CLIP.set(s.lightDir[0], s.lightDir[1], s.lightDir[2], 1.0f);
                    TMP_ROT_VP.transform(TMP_CLIP);
                    float rayIntensity = 0.0f;
                    float sx = 0.5f;
                    float sy = 0.5f;
                    if (TMP_CLIP.w > 0.001f) {
                        sx = (TMP_CLIP.x / TMP_CLIP.w) * 0.5f + 0.5f;
                        sy = (TMP_CLIP.y / TMP_CLIP.w) * 0.5f + 0.5f;
                        float dx = sx - 0.5f;
                        float dy = sy - 0.5f;
                        float offscreenFade = 1.0f - smoothstep(0.65f, 1.45f, (float) Math.sqrt(dx * dx + dy * dy));
                        float elevationBoost = 1.0f - smoothstep(0.12f, 0.68f, Math.max(0.0f, s.lightDir[1])) * 0.70f;
                        float weatherFade = 1.0f - s.rainStrength * 0.85f;
                        float nightScale = 0.25f + 0.75f * s.dayFactor;
                        rayIntensity = 0.36f * s.godraysStrength * offscreenFade * elevationBoost * weatherFade * nightScale;
                    }

                    if (rayIntensity > 0.001f) {
                        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, GODRAYS_HALF.fbo);
                        GL11.glViewport(0, 0, halfW, halfH);
                        GL20.glUseProgram(godraysProgram);
                        bindTex(0, depthTex, uRayDepth);
                        if (uRayLightPos >= 0) GL20.glUniform2f(uRayLightPos, sx, sy);
                        if (uRayColor >= 0) GL20.glUniform3f(uRayColor, s.lightColor[0], s.lightColor[1], s.lightColor[2]);
                        if (uRayIntensity >= 0) GL20.glUniform1f(uRayIntensity, rayIntensity);
                        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                        raysActiveThisFrame = true;
                    }
                }
            }

            // Final composite + optional FXAA 3.11 back into main framebuffer (depth buffer stays intact!).
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, mainFb.fbo);
            GL11.glViewport(0, 0, width, height);
            GL20.glUseProgram(compositeProgram);
            bindTex(0, SCENE_COPY.tex, uCompScene);
            bindTex(1, doBloom ? BLOOM_HALF_A.tex : SCENE_COPY.tex, uCompBloomHalf);
            bindTex(2, doBloom ? BLOOM_QUARTER_B.tex : SCENE_COPY.tex, uCompBloomQuarter);
            bindTex(3, raysActiveThisFrame ? GODRAYS_HALF.tex : SCENE_COPY.tex, uCompGodrays);
            if (uCompInvRes >= 0) GL20.glUniform2f(uCompInvRes, 1.0f / width, 1.0f / height);
            if (uCompBloomEnabled >= 0) GL20.glUniform1i(uCompBloomEnabled, doBloom ? 1 : 0);
            if (uCompBloomStrength >= 0) GL20.glUniform1f(uCompBloomStrength, s.bloomStrength);
            if (uCompGodraysEnabled >= 0) GL20.glUniform1i(uCompGodraysEnabled, raysActiveThisFrame ? 1 : 0);
            if (uCompFxaaEnabled >= 0) GL20.glUniform1i(uCompFxaaEnabled, doFxaa ? 1 : 0);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Solace post-process failed, disabling post-processing for this session", t);
            failed = true;
        } finally {
            for (int unit = 3; unit >= 1; unit--) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
                GlStateManager._bindTexture(0);
            }
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(prevTex0);
            GlStateManager._activeTexture(prevActiveTex);
            GL30.glBindVertexArray(prevVao);
            GL20.glUseProgram(prevProgram);
            GL11.glDepthMask(prevDepthMask);
            if (prevDepthTest) GL11.glEnable(GL11.GL_DEPTH_TEST);
            else GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (prevBlend) GL11.glEnable(GL11.GL_BLEND);
            else GL11.glDisable(GL11.GL_BLEND);
            if (prevCull) GL11.glEnable(GL11.GL_CULL_FACE);
            else GL11.glDisable(GL11.GL_CULL_FACE);
            if (prevScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            else GL11.glDisable(GL11.GL_SCISSOR_TEST);

            mainFb.beginWrite(false);
            GL11.glViewport(SAVED_VIEWPORT[0], SAVED_VIEWPORT[1], SAVED_VIEWPORT[2], SAVED_VIEWPORT[3]);
        }
    }

    private static void deleteBloomTargets() {
        BLOOM_HALF_A.delete();
        BLOOM_HALF_B.delete();
        BLOOM_QUARTER_A.delete();
        BLOOM_QUARTER_B.delete();
    }

    private static void bindTex(int unit, int texId, int uniformLoc) {
        GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
        GlStateManager._bindTexture(texId);
        if (uniformLoc >= 0) {
            GL20.glUniform1i(uniformLoc, unit);
        }
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - e0) / (e1 - e0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static boolean ensurePrograms() {
        if (compositeProgram != 0) {
            return true;
        }
        try {
            extractProgram = GlProgramHelper.compileProgram("post/fullscreen.vsh", "post/bloom_extract.fsh", "solace_bloom_extract");
            uExtractColor = GL20.glGetUniformLocation(extractProgram, "u_ColorTex");

            blurProgram = GlProgramHelper.compileProgram("post/fullscreen.vsh", "post/blur.fsh", "solace_blur");
            uBlurColor = GL20.glGetUniformLocation(blurProgram, "u_ColorTex");
            uBlurDir = GL20.glGetUniformLocation(blurProgram, "u_TexelDir");

            godraysProgram = GlProgramHelper.compileProgram("post/fullscreen.vsh", "post/godrays.fsh", "solace_godrays");
            uRayDepth = GL20.glGetUniformLocation(godraysProgram, "u_DepthTex");
            uRayLightPos = GL20.glGetUniformLocation(godraysProgram, "u_LightScreenPos");
            uRayColor = GL20.glGetUniformLocation(godraysProgram, "u_RayColor");
            uRayIntensity = GL20.glGetUniformLocation(godraysProgram, "u_Intensity");

            compositeProgram = GlProgramHelper.compileProgram("post/fullscreen.vsh", "post/composite_fxaa.fsh", "solace_composite");
            uCompScene = GL20.glGetUniformLocation(compositeProgram, "u_SceneTex");
            uCompBloomHalf = GL20.glGetUniformLocation(compositeProgram, "u_BloomHalfTex");
            uCompBloomQuarter = GL20.glGetUniformLocation(compositeProgram, "u_BloomQuarterTex");
            uCompGodrays = GL20.glGetUniformLocation(compositeProgram, "u_GodraysTex");
            uCompInvRes = GL20.glGetUniformLocation(compositeProgram, "u_InvResolution");
            uCompBloomEnabled = GL20.glGetUniformLocation(compositeProgram, "u_BloomEnabled");
            uCompBloomStrength = GL20.glGetUniformLocation(compositeProgram, "u_BloomStrength");
            uCompGodraysEnabled = GL20.glGetUniformLocation(compositeProgram, "u_GodraysEnabled");
            uCompFxaaEnabled = GL20.glGetUniformLocation(compositeProgram, "u_FxaaEnabled");
            return true;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Failed to compile Solace post-process shaders", t);
            cleanup();
            failed = true;
            return false;
        }
    }

    public static void cleanup() {
        SCENE_COPY.delete();
        BLOOM_HALF_A.delete();
        BLOOM_HALF_B.delete();
        BLOOM_QUARTER_A.delete();
        BLOOM_QUARTER_B.delete();
        GODRAYS_HALF.delete();
        if (extractProgram != 0) {
            GL20.glDeleteProgram(extractProgram);
            extractProgram = 0;
        }
        if (blurProgram != 0) {
            GL20.glDeleteProgram(blurProgram);
            blurProgram = 0;
        }
        if (godraysProgram != 0) {
            GL20.glDeleteProgram(godraysProgram);
            godraysProgram = 0;
        }
        if (compositeProgram != 0) {
            GL20.glDeleteProgram(compositeProgram);
            compositeProgram = 0;
        }
        GlProgramHelper.deleteEmptyVao();
        failed = false;
    }
}
