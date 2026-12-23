package com.solace.render;

import com.solace.SolaceClient;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderConstants;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderParser;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

final class GlProgramHelper {
    private static int emptyVao = 0;

    private GlProgramHelper() {
    }

    static int ensureEmptyVao() {
        if (emptyVao == 0) {
            emptyVao = GL30.glGenVertexArrays();
        }
        return emptyVao;
    }

    static void deleteEmptyVao() {
        if (emptyVao != 0) {
            GL30.glDeleteVertexArrays(emptyVao);
            emptyVao = 0;
        }
    }

    static int compileProgram(String vertPath, String fragPath, String debugName) {
        String vertRaw = ShaderLoader.getShaderSource(Identifier.of(SolaceClient.MOD_ID, vertPath));
        String fragRaw = ShaderLoader.getShaderSource(Identifier.of(SolaceClient.MOD_ID, fragPath));
        ShaderConstants empty = ShaderConstants.builder().build();
        String vertSrc = ShaderParser.parseShader(vertRaw, empty).src();
        String fragSrc = ShaderParser.parseShader(fragRaw, empty).src();

        int vert = 0;
        int frag = 0;
        try {
            vert = compileShader(GL20.GL_VERTEX_SHADER, vertSrc, debugName + ".vert");
            frag = compileShader(GL20.GL_FRAGMENT_SHADER, fragSrc, debugName + ".frag");
            int program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vert);
            GL20.glAttachShader(program, frag);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                String log = GL20.glGetProgramInfoLog(program);
                GL20.glDeleteProgram(program);
                throw new IllegalStateException("Failed to link Solace program " + debugName + ": " + log);
            }
            return program;
        } finally {
            if (vert != 0) {
                GL20.glDeleteShader(vert);
            }
            if (frag != 0) {
                GL20.glDeleteShader(frag);
            }
        }
    }

    private static int compileShader(int type, String src, String debugName) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, src);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("Failed to compile Solace shader " + debugName + ": " + log);
        }
        return shader;
    }

    static final class ColorTarget {
        int fbo;
        int tex;
        int width;
        int height;

        void ensure(int w, int h) {
            w = Math.max(1, w);
            h = Math.max(1, h);
            if (fbo != 0 && tex != 0 && width == w && height == h) {
                return;
            }
            delete();
            width = w;
            height = h;

            int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
            int prevActiveTex = GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
            com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
            int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

            try {
                tex = GL11.glGenTextures();
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(tex);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

                fbo = GL30.glGenFramebuffers();
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, tex, 0);

                int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    delete();
                    throw new IllegalStateException("Solace ColorTarget FBO incomplete: 0x" + Integer.toHexString(status));
                }
            } finally {
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(prevTex0);
                com.mojang.blaze3d.platform.GlStateManager._activeTexture(prevActiveTex);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            }
        }

        void delete() {
            if (fbo != 0) {
                GL30.glDeleteFramebuffers(fbo);
                fbo = 0;
            }
            if (tex != 0) {
                GL11.glDeleteTextures(tex);
                tex = 0;
            }
            width = 0;
            height = 0;
        }
    }
}
