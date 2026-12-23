package com.solace.render;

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
    private static final double REGION_HALF_X = RenderRegion.REGION_WIDTH * 8.0;
    private static final double REGION_HALF_Y = RenderRegion.REGION_HEIGHT * 8.0;
    private static final double REGION_HALF_Z = RenderRegion.REGION_LENGTH * 8.0;
    private static final double SECTION_HALF = 8.0;
    private static final double FRUSTUM_PADDING = 2.0;

    private static int shadowFbo = 0;
    private static int shadowDepthTex = 0;
    private static int currentResolution = 0;
    private static boolean dirty = true;

    private static int dummyDepthTex = 0;
    private static GlProgram<ShadowShaderInterface> shadowSolidProgram = null;
    private static GlProgram<ShadowShaderInterface> shadowCutoutProgram = null;
    private static boolean shaderCompileFailed = false;
    private static boolean renderingShadowPass = false;

    private static MultiDrawBatch drawBatch = null;
    private static final Matrix4f SHADOW_PROJECTION = new Matrix4f();
    private static final Matrix4f SHADOW_VIEW = new Matrix4f();
    private static final Vector3d TMP_FORWARD = new Vector3d();
    private static final Vector3d TMP_WORLD_UP = new Vector3d();
    private static final Vector3d TMP_RIGHT = new Vector3d();
    private static final Vector3d TMP_UP = new Vector3d();
    private static double shadowFracR = 0.0;
    private static double shadowFracU = 0.0;
    private static double shadowFracF = 0.0;
    private static float shadowDepthRange = 160.0f;

    private static final int[] SAVED_VIEWPORT = new int[4];
    private static final ByteBuffer SAVED_COLOR_MASK = ByteBuffer.allocateDirect(4);
    private static final float[] TEX_SHRINK = new float[2];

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

        if (!SolaceRuntime.isActive() || cfg.shadowQuality == SolaceConfig.ShadowQuality.OFF) {
            state.shadowEnabled = 0;
            if (shadowFbo != 0 || shadowDepthTex != 0) {
                deleteFramebuffer();
            }
            return;
        }

        if (state.dimensionType != 0
                || state.shadowVisibility <= 0.001f
                || shaderCompileFailed) {
            state.shadowEnabled = 0;
            return;
        }

        int desiredRes = cfg.shadowQuality.resolution;
        if (currentResolution != desiredRes || shadowFbo == 0 || shadowDepthTex == 0) {
            recreateFramebuffer(desiredRes);
        }
        dirty = false;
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
        computeTexCoordShrink();

        int camIntX = (int) camX;
        int camIntY = (int) camY;
        int camIntZ = (int) camZ;
        float camFracX = cameraFractional(camX, camIntX);
        float camFracY = cameraFractional(camY, camIntY);
        float camFracZ = cameraFractional(camZ, camIntZ);
        double limitXY = state.shadowDistance + FRUSTUM_PADDING;
        double limitZ = shadowDepthRange + FRUSTUM_PADDING;

        // Precompute exact AABB half-extents projected onto the light-space orthonormal axes.
        double absRx = Math.abs(TMP_RIGHT.x), absRy = Math.abs(TMP_RIGHT.y), absRz = Math.abs(TMP_RIGHT.z);
        double absUx = Math.abs(TMP_UP.x), absUy = Math.abs(TMP_UP.y), absUz = Math.abs(TMP_UP.z);
        double absFx = Math.abs(TMP_FORWARD.x), absFy = Math.abs(TMP_FORWARD.y), absFz = Math.abs(TMP_FORWARD.z);
        double regEr = REGION_HALF_X * absRx + REGION_HALF_Y * absRy + REGION_HALF_Z * absRz;
        double regEu = REGION_HALF_X * absUx + REGION_HALF_Y * absUy + REGION_HALF_Z * absUz;
        double regEf = REGION_HALF_X * absFx + REGION_HALF_Y * absFy + REGION_HALF_Z * absFz;
        double secEr = SECTION_HALF * (absRx + absRy + absRz);
        double secEu = SECTION_HALF * (absUx + absUy + absUz);
        double secEf = SECTION_HALF * (absFx + absFy + absFz);

        // Save all GL state mutated by the depth pass so both raw GL and GlStateManager stay consistent.
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, SAVED_VIEWPORT);
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean prevPolyOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float prevPolyFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float prevPolyUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, SAVED_COLOR_MASK);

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
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(0.75f, 1.5f);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

            CommandList cmdList = RenderDevice.INSTANCE.createCommandList();
            DefaultChunkRendererAccessor accessor = (DefaultChunkRendererAccessor) defaultRenderer;
            SharedQuadIndexBuffer sharedIndexBuffer = accessor.solace$getSharedIndexBuffer();

            // Depth-only SOLID pass (empty fragment shader preserves Early-Z).
            shadowSolidProgram.bind();
            ShadowShaderInterface solidShader = shadowSolidProgram.getInterface();
            solidShader.setupCommon(state.shadowMatrix, TEX_SHRINK[0], TEX_SHRINK[1], state);
            renderPassRegions(cmdList, accessor, sharedIndexBuffer, solidShader, regions,
                    DefaultTerrainRenderPasses.SOLID, camX, camY, camZ, camIntX, camIntY, camIntZ,
                    camFracX, camFracY, camFracZ, limitXY, limitZ, regEr, regEu, regEf, secEr, secEu, secEf);
            shadowSolidProgram.unbind();

            // Alpha-tested CUTOUT pass with mip LOD bias matching main chunk shader.
            shadowCutoutProgram.bind();
            ShadowShaderInterface cutoutShader = shadowCutoutProgram.getInterface();
            cutoutShader.setupCommon(state.shadowMatrix, TEX_SHRINK[0], TEX_SHRINK[1], state);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, TextureUtil.getBlockTextureId());
            renderPassRegions(cmdList, accessor, sharedIndexBuffer, cutoutShader, regions,
                    DefaultTerrainRenderPasses.CUTOUT, camX, camY, camZ, camIntX, camIntY, camIntZ,
                    camFracX, camFracY, camFracZ, limitXY, limitZ, regEr, regEu, regEf, secEr, secEu, secEf);
            shadowCutoutProgram.unbind();

            cmdList.flush();
            state.shadowEnabled = 1;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Solace shadow pass failed, disabling shadows for this session", t);
            state.shadowEnabled = 0;
            shaderCompileFailed = true;
        } finally {
            renderingShadowPass = false;

            GL11.glPolygonOffset(prevPolyFactor, prevPolyUnits);
            if (prevPolyOffset) {
                GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            } else {
                GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            }
            if (prevScissor) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            if (prevCull) {
                GL11.glEnable(GL11.GL_CULL_FACE);
            } else {
                GL11.glDisable(GL11.GL_CULL_FACE);
            }
            GL11.glDepthFunc(prevDepthFunc);
            GL11.glDepthMask(prevDepthMask);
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
            GL11.glColorMask(
                    SAVED_COLOR_MASK.get(0) != 0,
                    SAVED_COLOR_MASK.get(1) != 0,
                    SAVED_COLOR_MASK.get(2) != 0,
                    SAVED_COLOR_MASK.get(3) != 0
            );
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
            GL13.glActiveTexture(prevActiveTex);
            GL20.glUseProgram(prevProgram);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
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
            double camX,
            double camY,
            double camZ,
            int camIntX,
            int camIntY,
            int camIntZ,
            float camFracX,
            float camFracY,
            float camFracZ,
            double limitXY,
            double limitZ,
            double regEr,
            double regEu,
            double regEf,
            double secEr,
            double secEu,
            double secEf
    ) {
        for (RenderRegion region : regions) {
            RenderRegion.DeviceResources resources = region.getResources();
            if (resources == null) {
                continue;
            }
            SectionRenderDataStorage storage = region.getStorage(pass);
            if (storage == null) {
                continue;
            }

            if (!isBoxInShadowVolume(
                    region.getOriginX() + REGION_HALF_X - camX,
                    region.getOriginY() + REGION_HALF_Y - camY,
                    region.getOriginZ() + REGION_HALF_Z - camZ,
                    regEr, regEu, regEf, limitXY, limitZ)) {
                continue;
            }

            drawBatch.clear();
            int maxElements = fillRegionDrawBatch(
                    drawBatch, region, storage, camX, camY, camZ, limitXY, limitZ, secEr, secEu, secEf);
            if (drawBatch.isEmpty()) {
                continue;
            }

            sharedIndexBuffer.ensureCapacity(cmdList, maxElements);
            GlTessellation tessellation = rendererAccessor.solace$prepareTessellation(cmdList, resources);

            float offX = getCameraTranslation(region.getOriginX(), camIntX, camFracX);
            float offY = getCameraTranslation(region.getOriginY(), camIntY, camFracY);
            float offZ = getCameraTranslation(region.getOriginZ(), camIntZ, camFracZ);
            shader.setRegionOffset(offX, offY, offZ);

            try (DrawCommandList drawList = cmdList.beginTessellating(tessellation)) {
                drawList.multiDrawElementsBaseVertex(drawBatch, GlIndexType.UNSIGNED_INT);
            }
        }
    }

    private static int fillRegionDrawBatch(
            MultiDrawBatch batch,
            RenderRegion region,
            SectionRenderDataStorage storage,
            double camX,
            double camY,
            double camZ,
            double limitXY,
            double limitZ,
            double secEr,
            double secEu,
            double secEf
    ) {
        int baseChunkX = region.getChunkX();
        int baseChunkY = region.getChunkY();
        int baseChunkZ = region.getChunkZ();

        long pElemPtr = batch.pElementPointer;
        long pBaseVert = batch.pBaseVertex;
        long pElemCount = batch.pElementCount;
        int size = batch.size;
        int maxElementCount = 0;

        for (int sectionIdx = 0; sectionIdx < RenderRegion.REGION_SIZE; sectionIdx++) {
            RenderSection section = region.getSection(sectionIdx);
            if (section == null || !section.isBuilt()) {
                continue;
            }

            int secX = baseChunkX + LocalSectionIndex.unpackX(sectionIdx);
            int secY = baseChunkY + LocalSectionIndex.unpackY(sectionIdx);
            int secZ = baseChunkZ + LocalSectionIndex.unpackZ(sectionIdx);
            if (!isBoxInShadowVolume(
                    (secX * 16.0 + SECTION_HALF) - camX,
                    (secY * 16.0 + SECTION_HALF) - camY,
                    (secZ * 16.0 + SECTION_HALF) - camZ,
                    secEr, secEu, secEf, limitXY, limitZ)) {
                continue;
            }

            long pData = storage.getDataPointer(sectionIdx);
            int mask = SectionRenderDataUnsafe.getSliceMask(pData) & ModelQuadFacing.ALL;
            if (mask == 0 || SectionRenderDataUnsafe.isLocalIndex(pData)) {
                continue;
            }

            long totalVertices = 0L;
            for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
                totalVertices += SectionRenderDataUnsafe.getVertexCount(pData, facing);
            }
            int elementCount = (int) ((totalVertices >>> 2) * 6L);
            if (elementCount <= 0) {
                continue;
            }
            if (elementCount > maxElementCount) {
                maxElementCount = elementCount;
            }

            int baseVertex = (int) SectionRenderDataUnsafe.getBaseVertex(pData);
            long elementPointer = SectionRenderDataUnsafe.getBaseElement(pData) << 2;
            MemoryUtil.memPutInt(pBaseVert + ((long) size << 2), baseVertex);
            MemoryUtil.memPutInt(pElemCount + ((long) size << 2), elementCount);
            MemoryUtil.memPutAddress(pElemPtr + ((long) size << Pointer.POINTER_SHIFT), elementPointer);
            size++;
        }

        batch.size = size;
        return maxElementCount;
    }

    /**
     * Exact separating-axis test of a camera-relative axis-aligned box against the
     * snapped light-space orthographic shadow volume.
     */
    private static boolean isBoxInShadowVolume(
            double relCx,
            double relCy,
            double relCz,
            double er,
            double eu,
            double ef,
            double limitXY,
            double limitZ
    ) {
        double lr = relCx * TMP_RIGHT.x + relCy * TMP_RIGHT.y + relCz * TMP_RIGHT.z + shadowFracR;
        if (lr + er < -limitXY || lr - er > limitXY) {
            return false;
        }
        double lu = relCx * TMP_UP.x + relCy * TMP_UP.y + relCz * TMP_UP.z + shadowFracU;
        if (lu + eu < -limitXY || lu - eu > limitXY) {
            return false;
        }
        double lf = relCx * TMP_FORWARD.x + relCy * TMP_FORWARD.y + relCz * TMP_FORWARD.z + shadowFracF;
        return !(lf + ef < -limitZ || lf - ef > limitZ);
    }

    private static float cameraFractional(double coord, int intCoord) {
        float frac = (float) (coord - intCoord);
        float modifier = Math.copySign(128.0f, frac);
        return (frac + modifier) - modifier;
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

        shadowFracR = camR - Math.floor(camR / texelSize) * texelSize;
        shadowFracU = camU - Math.floor(camU / texelSize) * texelSize;
        shadowFracF = camF - Math.floor(camF / texelSize) * texelSize;

        SHADOW_VIEW.set(
                (float) TMP_RIGHT.x, (float) TMP_UP.x, (float) TMP_FORWARD.x, 0.0f,
                (float) TMP_RIGHT.y, (float) TMP_UP.y, (float) TMP_FORWARD.y, 0.0f,
                (float) TMP_RIGHT.z, (float) TMP_UP.z, (float) TMP_FORWARD.z, 0.0f,
                (float) shadowFracR, (float) shadowFracU, (float) shadowFracF, 1.0f
        );

        shadowDepthRange = Math.max(shadowDistance * 2.5f, 160.0f);
        SHADOW_PROJECTION.identity().ortho(
                -shadowDistance, shadowDistance,
                -shadowDistance, shadowDistance,
                -shadowDepthRange, shadowDepthRange
        );

        SHADOW_PROJECTION.mul(SHADOW_VIEW, out);
    }

    private static void computeTexCoordShrink() {
        TextureAtlasAccessor atlas = (TextureAtlasAccessor) MinecraftClient.getInstance()
                .getTextureManager()
                .getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        double subTexel = 1 << GLRenderDevice.INSTANCE.getSubTexelPrecisionBits();
        TEX_SHRINK[0] = (float) (TEXTURE_SHRINK_BASE - (1.0 / atlas.sodium$getWidth() / subTexel));
        TEX_SHRINK[1] = (float) (TEXTURE_SHRINK_BASE - (1.0 / atlas.sodium$getHeight() / subTexel));
    }

    private static boolean ensureResources() {
        if (drawBatch == null) {
            drawBatch = new MultiDrawBatch(RenderRegion.REGION_SIZE);
        }
        if (shadowSolidProgram != null && shadowCutoutProgram != null) {
            return true;
        }
        try {
            ShaderConstants.Builder constantsBuilder = ShaderConstants.builder();
            constantsBuilder.add("USE_VERTEX_COMPRESSION");
            constantsBuilder.add("MAX_TEXTURE_LOD_BIAS", String.valueOf(RenderDevice.INSTANCE.getMaxTextureLodBias()));
            ShaderConstants constants = constantsBuilder.build();
            if (shadowSolidProgram == null) {
                shadowSolidProgram = compileShadowProgram(
                        "shadow_solid", "shadow/shadow_solid.vsh", "shadow/shadow_solid.fsh", constants);
            }
            if (shadowCutoutProgram == null) {
                shadowCutoutProgram = compileShadowProgram(
                        "shadow", "shadow/shadow.vsh", "shadow/shadow.fsh", constants);
            }
            return true;
        } catch (Throwable t) {
            SolaceClient.LOGGER.error("Failed to compile Solace shadow shader", t);
            if (shadowSolidProgram != null) {
                shadowSolidProgram.delete();
                shadowSolidProgram = null;
            }
            if (shadowCutoutProgram != null) {
                shadowCutoutProgram.delete();
                shadowCutoutProgram = null;
            }
            shaderCompileFailed = true;
            return false;
        }
    }

    private static GlProgram<ShadowShaderInterface> compileShadowProgram(
            String name, String vertPath, String fragPath, ShaderConstants constants
    ) {
        GlShader vert = null;
        GlShader frag = null;
        try {
            vert = ShaderLoader.loadShader(
                    ShaderType.VERTEX, Identifier.of(SolaceClient.MOD_ID, vertPath), constants);
            frag = ShaderLoader.loadShader(
                    ShaderType.FRAGMENT, Identifier.of(SolaceClient.MOD_ID, fragPath), constants);
            return GlProgram.builder(Identifier.of(SolaceClient.MOD_ID, name))
                    .attachShader(vert)
                    .attachShader(frag)
                    .bindAttribute("a_Position", 0)
                    .bindAttribute("a_Color", 1)
                    .bindAttribute("a_TexCoord", 2)
                    .bindAttribute("a_LightAndData", 3)
                    .link(ShadowShaderInterface::new);
        } finally {
            if (vert != null) {
                vert.delete();
            }
            if (frag != null) {
                frag.delete();
            }
        }
    }

    private static void recreateFramebuffer(int resolution) {
        deleteFramebuffer();

        if (resolution <= 0) {
            currentResolution = 0;
            return;
        }

        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        try {
            shadowDepthTex = GL11.glGenTextures();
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
                deleteFramebuffer();
                return;
            }

            currentResolution = resolution;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
            GL13.glActiveTexture(prevActiveTex);
        }
    }

    private static int ensureDummyDepthTexture() {
        if (dummyDepthTex != 0) {
            return dummyDepthTex;
        }
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        try {
            dummyDepthTex = GL11.glGenTextures();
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
            return dummyDepthTex;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
            GL13.glActiveTexture(prevActiveTex);
        }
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
        if (shadowSolidProgram != null) {
            shadowSolidProgram.delete();
            shadowSolidProgram = null;
        }
        if (shadowCutoutProgram != null) {
            shadowCutoutProgram.delete();
            shadowCutoutProgram = null;
        }
        if (drawBatch != null) {
            drawBatch.delete();
            drawBatch = null;
        }
        shaderCompileFailed = false;
        dirty = true;
    }
}
