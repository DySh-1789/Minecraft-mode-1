package com.solace.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.solace.SolaceClient;
import com.solace.SolaceRuntime;
import com.solace.config.ConfigManager;
import com.solace.config.SolaceConfig;
import com.solace.mixin.DefaultChunkRendererAccessor;
import com.solace.mixin.RenderSectionManagerAccessor;
import com.solace.mixin.SodiumWorldRendererAccessor;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.gl.device.DrawCommandList;
import net.caffeinemc.mods.sodium.client.gl.device.GLRenderDevice;
import net.caffeinemc.mods.sodium.client.gl.device.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.gl.device.RenderDevice;
import net.caffeinemc.mods.sodium.client.gl.shader.GlProgram;
import net.caffeinemc.mods.sodium.client.gl.shader.GlShader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderConstants;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderType;
import net.caffeinemc.mods.sodium.client.gl.tessellation.GlIndexType;
import net.caffeinemc.mods.sodium.client.gl.tessellation.GlTessellation;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.LocalSectionIndex;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.SharedQuadIndexBuffer;
import net.caffeinemc.mods.sodium.client.render.chunk.data.SectionRenderDataStorage;
import net.caffeinemc.mods.sodium.client.render.chunk.data.SectionRenderDataUnsafe;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.caffeinemc.mods.sodium.client.util.TextureUtil;
import net.caffeinemc.mods.sodium.mixin.core.render.texture.TextureAtlasAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Collection;

public final class ShadowPassManager {
    private static final float[] BORDER_WHITE = {1.0f, 1.0f, 1.0f, 1.0f};
    private static final double TEXTURE_SHRINK_BASE = 3.0517578125E-5; // 1.0 / 32768.0 (matches Sodium)

    private static int shadowFbo = 0;
    private static int shadowDepthTex = 0;
    private static int currentResolution = 0;
    private static boolean dirty = true;

    private static int dummyDepthTex = 0;
    private static GlProgram<ShadowShaderInterface> shadowProgram = null;
    private static boolean shaderCompileFailed = false;
    private static boolean renderingShadowPass = false;

    private static MultiDrawBatch drawBatch = null;
    private static final Matrix4f SHADOW_PROJECTION = new Matrix4f();
    private static final Matrix4f SHADOW_VIEW = new Matrix4f();
    private static final Vector3d TMP_FORWARD = new Vector3d();
    private static final Vector3d TMP_WORLD_UP = new Vector3d();
    private static final Vector3d TMP_RIGHT = new Vector3d();
    private static final Vector3d TMP_UP = new Vector3d();
    private static final int[] SAVED_VIEWPORT = new int[4];

    private ShadowPassManager() {
    }

    public static void markDirty() {
        dirty = true;
    }

    public static boolean isRenderingShadowPass() {
        return renderingShadowPass;
    }

    /**
     * Returns the shadow map texture ID, or a valid 1x1 white depth texture when shadows are off
     * so sampler2DShadow bindings stay driver-clean across all dimensions.
     */
    public static int getBoundShadowTextureId() {
        if (shadowDepthTex != 0 && SolaceRuntime.getUniforms().shadowEnabled != 0) {
            return shadowDepthTex;
        }
        return ensureDummyDepthTexture();
    }

    public static void renderShadowPass(SodiumWorldRenderer worldRenderer, double camX, double camY, double camZ) {
        SolaceUniformState state = SolaceRuntime.getUniforms();
        SolaceConfig cfg = ConfigManager.get();

        if (!SolaceRuntime.isActive()
                || state.dimensionType != 0
                || cfg.shadowQuality == SolaceConfig.ShadowQuality.OFF
                || state.shadowVisibility <= 0.001f
                || shaderCompileFailed) {
            state.shadowEnabled = 0;
            return;
        }

        int desiredRes = cfg.shadowQuality.resolution;
        if (dirty || currentResolution != desiredRes || shadowFbo == 0 || shadowDepthTex == 0) {
            recreateFramebuffer(desiredRes);
            dirty = false;
        }
        if (shadowFbo == 0 || shadowDepthTex == 0) {
            state.shadowEnabled = 0;
            return;
        }

        if (!ensureResources()) {
            state.shadowEnabled = 0;
            return;
        }

        RenderSectionManager sectionManager = ((SodiumWorldRendererAccessor) worldRenderer).solace$getRenderSectionManager();
        if (sectionManager == null) {
            state.shadowEnabled = 0;
            return;
        }

        ChunkRenderer chunkRenderer = ((RenderSectionManagerAccessor) sectionManager).solace$getChunkRenderer();
        if (!(chunkRenderer instanceof DefaultChunkRenderer defaultRenderer)) {
            state.shadowEnabled = 0;
            return;
        }

        Collection<RenderRegion> regions = ((RenderSectionManagerAccessor) sectionManager).solace$getRegions().getLoadedRegions();
        if (regions.isEmpty()) {
            state.shadowEnabled = 0;
            return;
        }

        updateShadowMatrix(camX, camY, camZ, state.shadowDistance, desiredRes, state.shadowMatrix);

        float[] texShrink = computeTexCoordShrink();
        CameraTransform cam = new CameraTransform(camX, camY, camZ);
        double maxDist = state.shadowDistance + 24.0;
        double maxDistSq = maxDist * maxDist;

        // Save relevant GL state before entering the depth pass.
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, SAVED_VIEWPORT);
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevPolyOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);

        renderingShadowPass = true;
        try {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, shadowFbo);
            GL11.glViewport(0, 0, desiredRes, desiredRes);
            GL11.glColorMask(false, false, false, false);
            GL11.glDepthMask(true);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(2.0f, 4.0f);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

            shadowProgram.bind();
            ShadowShaderInterface shader = shadowProgram.getInterface();
            shader.setupCommon(state.shadowMatrix, texShrink[0], texShrink[1], state);

            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(TextureUtil.getBlockTextureId());

            CommandList cmdList = RenderDevice.INSTANCE.createCommandList();
            DefaultChunkRendererAccessor accessor = (DefaultChunkRendererAccessor) defaultRenderer;
            SharedQuadIndexBuffer sharedIndexBuffer = accessor.solace$getSharedIndexBuffer();

            renderPassRegions(cmdList, accessor, sharedIndexBuffer, shader, regions,
                    DefaultTerrainRenderPasses.SOLID, false, cam, maxDistSq);
            renderPassRegions(cmdList, accessor, sharedIndexBuffer, shader, regions,
                    DefaultTerrainRenderPasses.CUTOUT, true, cam, maxDistSq);

            cmdList.flush();
            shadowProgram.unbind();
            state.shadowEnabled = 1;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Solace shadow pass failed, disabling shadows for this session", t);
            state.shadowEnabled = 0;
            shaderCompileFailed = true;
        } finally {
            renderingShadowPass = false;

            GL11.glPolygonOffset(0.0f, 0.0f);
            if (!prevPolyOffset) {
                GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            }
            if (prevCull) {
                GL11.glEnable(GL11.GL_CULL_FACE);
            } else {
                GL11.glDisable(GL11.GL_CULL_FACE);
            }
            if (prevDepthTest) {
                GL11.glEnable(GL11.GL_DEPTH_TEST);
            } else {
                GL11.glDisable(GL11.GL_DEPTH_TEST);
            }
            if (prevBlend) {
                GL11.glEnable(GL11.GL_BLEND);
            } else {
                GL11.glDisable(GL11.GL_BLEND);
            }
            GL11.glColorMask(true, true, true, true);
            GlStateManager._activeTexture(prevActiveTex);
            GL20.glUseProgram(prevProgram);

            MinecraftClient.getInstance().getFramebuffer().beginWrite(false);
            GL11.glViewport(SAVED_VIEWPORT[0], SAVED_VIEWPORT[1], SAVED_VIEWPORT[2], SAVED_VIEWPORT[3]);
        }
    }

    private static void renderPassRegions(
            CommandList cmdList,
            DefaultChunkRendererAccessor rendererAccessor,
            SharedQuadIndexBuffer sharedIndexBuffer,
            ShadowShaderInterface shader,
            Collection<RenderRegion> regions,
            TerrainRenderPass pass,
            boolean alphaTest,
            CameraTransform cam,
            double maxDistSq
    ) {
        shader.setAlphaTest(alphaTest);

        for (RenderRegion region : regions) {
            RenderRegion.DeviceResources resources = region.getResources();
            if (resources == null) {
                continue;
            }
            SectionRenderDataStorage storage = region.getStorage(pass);
            if (storage == null) {
                continue;
            }

            if (!isRegionWithinRange(region, cam.x, cam.y, cam.z, maxDistSq)) {
                continue;
            }

            drawBatch.clear();
            fillRegionDrawBatch(drawBatch, region, storage, cam, maxDistSq);
            if (drawBatch.isEmpty()) {
                continue;
            }

            sharedIndexBuffer.ensureCapacity(cmdList, drawBatch.getIndexBufferSize());
            GlTessellation tessellation = rendererAccessor.solace$prepareTessellation(cmdList, region);

            float offX = getCameraTranslation(region.getOriginX(), cam.intX, cam.fracX);
            float offY = getCameraTranslation(region.getOriginY(), cam.intY, cam.fracY);
            float offZ = getCameraTranslation(region.getOriginZ(), cam.intZ, cam.fracZ);
            shader.setRegionOffset(offX, offY, offZ);

            try (DrawCommandList drawList = cmdList.beginTessellating(tessellation)) {
                drawList.multiDrawElementsBaseVertex(drawBatch, GlIndexType.UNSIGNED_INT);
            }
        }
    }

    private static void fillRegionDrawBatch(
            MultiDrawBatch batch,
            RenderRegion region,
            SectionRenderDataStorage storage,
            CameraTransform cam,
            double maxDistSq
    ) {
        int baseChunkX = region.getChunkX();
        int baseChunkY = region.getChunkY();
        int baseChunkZ = region.getChunkZ();

        long pElemPtr = batch.pElementPointer;
        long pBaseVert = batch.pBaseVertex;
        long pElemCount = batch.pElementCount;
        int size = batch.size;

        for (int sectionIdx = 0; sectionIdx < RenderRegion.REGION_SIZE; sectionIdx++) {
            RenderSection section = region.getSection(sectionIdx);
            if (section == null || !section.isBuilt()) {
                continue;
            }

            int secX = baseChunkX + LocalSectionIndex.unpackX(sectionIdx);
            int secY = baseChunkY + LocalSectionIndex.unpackY(sectionIdx);
            int secZ = baseChunkZ + LocalSectionIndex.unpackZ(sectionIdx);
            double dx = (secX * 16.0 + 8.0) - cam.x;
            double dz = (secZ * 16.0 + 8.0) - cam.z;
            double dy = (secY * 16.0 + 8.0) - cam.y;
            // Generous vertical allowance so tall mountains/trees above or below cast accurate shadows.
            if (dx * dx + dz * dz > maxDistSq || Math.abs(dy) > 160.0) {
                continue;
            }

            long pData = storage.getDataPointer(sectionIdx);
            int mask = SectionRenderDataUnsafe.getSliceMask(pData) & ModelQuadFacing.ALL;
            if (mask == 0) {
                continue;
            }

            for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
                if ((mask & (1 << facing)) == 0) {
                    continue;
                }
                int count = (int) SectionRenderDataUnsafe.getElementCount(pData, facing);
                if (count <= 0) {
                    continue;
                }
                int baseVertex = (int) SectionRenderDataUnsafe.getVertexOffset(pData, facing);
                MemoryUtil.memPutInt(pBaseVert + ((long) size << 2), baseVertex);
                MemoryUtil.memPutInt(pElemCount + ((long) size << 2), count);
                MemoryUtil.memPutAddress(pElemPtr + ((long) size << Pointer.POINTER_SHIFT), 0L);
                size++;
            }
        }

        batch.size = size;
    }

    private static boolean isRegionWithinRange(RenderRegion region, double camX, double camY, double camZ, double maxDistSq) {
        double minX = region.getOriginX();
        double minZ = region.getOriginZ();
        double maxX = minX + (RenderRegion.REGION_WIDTH * 16.0);
        double maxZ = minZ + (RenderRegion.REGION_LENGTH * 16.0);

        double cx = Math.max(minX, Math.min(camX, maxX));
        double cz = Math.max(minZ, Math.min(camZ, maxZ));
        double dx = cx - camX;
        double dz = cz - camZ;
        return (dx * dx + dz * dz) <= maxDistSq;
    }

    private static float getCameraTranslation(int chunkBlockOrigin, int camInt, float camFrac) {
        return (chunkBlockOrigin - camInt) - camFrac;
    }

    /**
     * Computes a camera-relative orthographic shadow view-projection matrix snapped to light-space
     * texels using double precision to eliminate edge shimmering at any world coordinate.
     */
    private static void updateShadowMatrix(
            double camX,
            double camY,
            double camZ,
            float shadowDistance,
            int mapSize,
            Matrix4f out
    ) {
        Vector3f lightDir = SolaceRuntime.getShadowLightDir();
        TMP_FORWARD.set(lightDir.x, lightDir.y, lightDir.z).normalize();
        if (Math.abs(TMP_FORWARD.y) > 0.98) {
            TMP_WORLD_UP.set(0.0, 0.0, 1.0);
        } else {
            TMP_WORLD_UP.set(0.0, 1.0, 0.0);
        }

        TMP_WORLD_UP.cross(TMP_FORWARD, TMP_RIGHT).normalize();
        TMP_FORWARD.cross(TMP_RIGHT, TMP_UP).normalize();

        double texelSize = (2.0 * shadowDistance) / mapSize;
        double camR = camX * TMP_RIGHT.x + camY * TMP_RIGHT.y + camZ * TMP_RIGHT.z;
        double camU = camX * TMP_UP.x + camY * TMP_UP.y + camZ * TMP_UP.z;
        double camF = camX * TMP_FORWARD.x + camY * TMP_FORWARD.y + camZ * TMP_FORWARD.z;

        double fracR = camR - Math.floor(camR / texelSize) * texelSize;
        double fracU = camU - Math.floor(camU / texelSize) * texelSize;
        double fracF = camF - Math.floor(camF / texelSize) * texelSize;

        SHADOW_VIEW.set(
                (float) TMP_RIGHT.x, (float) TMP_UP.x, (float) TMP_FORWARD.x, 0.0f,
                (float) TMP_RIGHT.y, (float) TMP_UP.y, (float) TMP_FORWARD.y, 0.0f,
                (float) TMP_RIGHT.z, (float) TMP_UP.z, (float) TMP_FORWARD.z, 0.0f,
                (float) fracR,       (float) fracU,    (float) fracF,         1.0f
        );

        float depthRange = Math.max(shadowDistance * 2.5f, 160.0f);
        SHADOW_PROJECTION.identity().ortho(
                -shadowDistance, shadowDistance,
                -shadowDistance, shadowDistance,
                -depthRange, depthRange
        );

        SHADOW_PROJECTION.mul(SHADOW_VIEW, out);
    }

    private static float[] computeTexCoordShrink() {
        TextureAtlasAccessor atlas = (TextureAtlasAccessor) MinecraftClient.getInstance()
                .getTextureManager()
                .getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        double subTexel = 1 << GLRenderDevice.INSTANCE.getSubTexelPrecisionBits();
        float sx = (float) (TEXTURE_SHRINK_BASE - (1.0 / atlas.getWidth() / subTexel));
        float sy = (float) (TEXTURE_SHRINK_BASE - (1.0 / atlas.getHeight() / subTexel));
        return new float[]{sx, sy};
    }

    private static boolean ensureResources() {
        if (drawBatch == null) {
            drawBatch = new MultiDrawBatch(ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE + 1);
        }
        if (shadowProgram != null) {
            return true;
        }
        try {
            ShaderConstants.Builder constantsBuilder = ShaderConstants.builder();
            constantsBuilder.add("USE_VERTEX_COMPRESSION");
            ShaderConstants constants = constantsBuilder.build();
            GlShader vert = ShaderLoader.loadShader(
                    ShaderType.VERTEX, Identifier.of(SolaceClient.MOD_ID, "shadow/shadow.vsh"), constants);
            GlShader frag = ShaderLoader.loadShader(
                    ShaderType.FRAGMENT, Identifier.of(SolaceClient.MOD_ID, "shadow/shadow.fsh"), constants);
            try {
                shadowProgram = GlProgram.builder(Identifier.of(SolaceClient.MOD_ID, "shadow"))
                        .attachShader(vert)
                        .attachShader(frag)
                        .bindAttribute("a_Position", 0)
                        .bindAttribute("a_Color", 1)
                        .bindAttribute("a_TexCoord", 2)
                        .bindAttribute("a_LightAndData", 3)
                        .bindFragmentData("fragColor", 0)
                        .link(ShadowShaderInterface::new);
            } finally {
                vert.delete();
                frag.delete();
            }
            return true;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Failed to compile Solace shadow shader", t);
            shaderCompileFailed = true;
            return false;
        }
    }

    private static void recreateFramebuffer(int resolution) {
        deleteFramebuffer();

        if (resolution <= 0) {
            currentResolution = 0;
            return;
        }

        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        shadowDepthTex = GL11.glGenTextures();
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, shadowDepthTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24,
                resolution, resolution, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_BORDER);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_BORDER);
        GL11.glTexParameterfv(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_BORDER_COLOR, BORDER_WHITE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_FUNC, GL11.GL_LEQUAL);

        shadowFbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, shadowFbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL11.GL_TEXTURE_2D, shadowDepthTex, 0);
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);

        int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            SolaceClient.LOGGER.error("Solace shadow framebuffer incomplete (status 0x{})", Integer.toHexString(status));
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
            GL13.glActiveTexture(prevActiveTex);
            deleteFramebuffer();
            return;
        }

        currentResolution = resolution;
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        GL13.glActiveTexture(prevActiveTex);
    }

    private static int ensureDummyDepthTexture() {
        if (dummyDepthTex != 0) {
            return dummyDepthTex;
        }
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        dummyDepthTex = GL11.glGenTextures();
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, dummyDepthTex);
        FloatBuffer data = MemoryUtil.memAllocFloat(1);
        try {
            data.put(1.0f).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24,
                    1, 1, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, data);
        } finally {
            MemoryUtil.memFree(data);
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_BORDER);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_BORDER);
        GL11.glTexParameterfv(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_BORDER_COLOR, BORDER_WHITE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_FUNC, GL11.GL_LEQUAL);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        GL13.glActiveTexture(prevActiveTex);
        return dummyDepthTex;
    }

    private static void deleteFramebuffer() {
        if (shadowFbo != 0) {
            GL30.glDeleteFramebuffers(shadowFbo);
            shadowFbo = 0;
        }
        if (shadowDepthTex != 0) {
            GL11.glDeleteTextures(shadowDepthTex);
            shadowDepthTex = 0;
        }
        currentResolution = 0;
    }

    public static void cleanup() {
        deleteFramebuffer();
        if (dummyDepthTex != 0) {
            GL11.glDeleteTextures(dummyDepthTex);
            dummyDepthTex = 0;
        }
        if (shadowProgram != null) {
            shadowProgram.delete();
            shadowProgram = null;
        }
        if (drawBatch != null) {
            drawBatch.delete();
            drawBatch = null;
        }
        shaderCompileFailed = false;
        dirty = true;
    }
}
