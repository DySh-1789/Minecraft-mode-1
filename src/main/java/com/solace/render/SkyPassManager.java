package com.solace.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.solace.SolaceClient;
import com.solace.SolaceRuntime;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class SkyPassManager {
    private static int program = 0;
    private static boolean failed = false;

    private static int uInvViewProj = -1;
    private static int uSunDir = -1;
    private static int uDayFactor = -1;
    private static int uRainStrength = -1;
    private static int uTime = -1;
    private static int uCloudsEnabled = -1;
    private static int uDimension = -1;
    private static int uToneMappingMode = -1;
    private static int uSaturation = -1;

    private static final Matrix4f TMP_ROT_VIEW = new Matrix4f();
    private static final Matrix4f TMP_INV_VP = new Matrix4f();
    private static final float[] MAT_BUF = new float[16];

    private SkyPassManager() {
    }

    public static boolean hasFailed() {
        return failed;
    }

    public static boolean renderSky(Matrix4fc positionMatrix, Matrix4fc projectionMatrix) {
        SolaceUniformState s = SolaceRuntime.getUniforms();
        if (failed || s.dimensionType == 1) {
            return false;
        }
        if (!ensureProgram()) {
            return false;
        }

        // Remove camera translation so rays depend only on look direction.
        TMP_ROT_VIEW.set(positionMatrix);
        TMP_ROT_VIEW.m30(0.0f);
        TMP_ROT_VIEW.m31(0.0f);
        TMP_ROT_VIEW.m32(0.0f);
        TMP_INV_VP.set(projectionMatrix).mul(TMP_ROT_VIEW).invert();
        TMP_INV_VP.get(MAT_BUF);

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);

            GL20.glUseProgram(program);
            if (uInvViewProj >= 0) GL20.glUniformMatrix4fv(uInvViewProj, false, MAT_BUF);
            if (uSunDir >= 0) GL20.glUniform3f(uSunDir, s.sunDir[0], s.sunDir[1], s.sunDir[2]);
            if (uDayFactor >= 0) GL20.glUniform1f(uDayFactor, s.dayFactor);
            if (uRainStrength >= 0) GL20.glUniform1f(uRainStrength, s.rainStrength);
            if (uTime >= 0) GL20.glUniform1f(uTime, s.timeSeconds);
            if (uCloudsEnabled >= 0) GL20.glUniform1i(uCloudsEnabled, s.cloudsEnabled);
            if (uDimension >= 0) GL20.glUniform1i(uDimension, s.dimensionType);
            if (uToneMappingMode >= 0) GL20.glUniform1i(uToneMappingMode, s.toneMappingMode);
            if (uSaturation >= 0) GL20.glUniform1f(uSaturation, s.saturation);

            GL30.glBindVertexArray(GlProgramHelper.ensureEmptyVao());
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            return true;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Solace sky pass failed, disabling custom sky for this session", t);
            failed = true;
            return false;
        } finally {
            GL30.glBindVertexArray(prevVao);
            GL20.glUseProgram(prevProgram);
            GL11.glDepthMask(prevDepthMask);
            if (prevDepthTest) GL11.glEnable(GL11.GL_DEPTH_TEST);
            else GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (prevCull) GL11.glEnable(GL11.GL_CULL_FACE);
            else GL11.glDisable(GL11.GL_CULL_FACE);
            if (prevBlend) GL11.glEnable(GL11.GL_BLEND);
            else GL11.glDisable(GL11.GL_BLEND);
            if (prevScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GlStateManager._activeTexture(prevActiveTex);
        }
    }

    private static boolean ensureProgram() {
        if (program != 0) {
            return true;
        }
        try {
            program = GlProgramHelper.compileProgram("sky/sky.vsh", "sky/sky.fsh", "solace_sky");
            uInvViewProj = GL20.glGetUniformLocation(program, "u_InvViewProj");
            uSunDir = GL20.glGetUniformLocation(program, "u_SolaceSunDir");
            uDayFactor = GL20.glGetUniformLocation(program, "u_SolaceDayFactor");
            uRainStrength = GL20.glGetUniformLocation(program, "u_SolaceRainStrength");
            uTime = GL20.glGetUniformLocation(program, "u_SolaceTime");
            uCloudsEnabled = GL20.glGetUniformLocation(program, "u_SolaceCloudsEnabled");
            uDimension = GL20.glGetUniformLocation(program, "u_SolaceDimension");
            uToneMappingMode = GL20.glGetUniformLocation(program, "u_SolaceToneMappingMode");
            uSaturation = GL20.glGetUniformLocation(program, "u_SolaceSaturation");
            return true;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Failed to compile Solace sky shader", t);
            failed = true;
            return false;
        }
    }

    public static void cleanup() {
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }
        GlProgramHelper.deleteEmptyVao();
        failed = false;
    }
}
