package de.naro.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Zeichnet durchsichtige Boxen mit Rand durch Wände:
 *  - roter Hitbox-Würfel um jeden sichtbaren Gegner (wenn Hitbox AN)
 *  - Obi-Trap-Vorschau (wenn Obi Trap AN und Obsidian in der Hand)
 * Aufbau nach dem offiziellen Fabric-Beispiel für 26.1.2 (eigene Render-Pipeline).
 */
public final class NaroRender {
    private record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
                       float r, float g, float b, float a) {}

    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(NaroClient.MOD_ID, "pipeline/naro_boxes_through_walls"))
                    .withDepthStencilState(Optional.empty())
                    .build());

    private static final ByteBufferBuilder ALLOCATOR = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();

    private static BufferBuilder buffer;
    private static MappableRingBuffer vertexBuffer;
    private static volatile List<Box> boxes = List.of();

    // Farben (r, g, b, a)
    private static final float[] RED_FILL = {1.0f, 0.1f, 0.1f, 0.10f};
    private static final float[] RED_EDGE = {1.0f, 0.1f, 0.1f, 0.95f};
    private static final float[] DIM_FILL = {0.8f, 0.2f, 0.2f, 0.05f};
    private static final float[] DIM_EDGE = {0.8f, 0.2f, 0.2f, 0.55f};
    private static final float[] TRAP_FILL = {0.55f, 0.25f, 1.0f, 0.28f};
    private static final float[] TRAP_EDGE = {0.80f, 0.60f, 1.0f, 0.95f};
    private static final float[] WEB_FILL = {1.0f, 1.0f, 1.0f, 0.25f};
    private static final float[] WEB_EDGE = {1.0f, 1.0f, 1.0f, 0.95f};

    public static void register() {
        LevelRenderEvents.END_EXTRACTION.register(NaroRender::extract);
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(NaroRender::renderAndDraw);
    }

    // ---------------------------------------------------------------- Extraktion

    private static void extract(LevelExtractionContext context) {
        List<Box> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p != null && mc.level != null) {
            if (NaroState.bigHitbox) addHitboxes(mc, p, out);
            addTrapPreview(mc, out);
        }
        boxes = out;
    }

    private static void addHitboxes(Minecraft mc, LocalPlayer p, List<Box> out) {
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        double extra = NaroState.hitboxHalf();
        Vec3 eye = p.getEyePosition();

        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(32.0), NaroClient::isValidTarget)) {
            if (!(e instanceof LivingEntity)) continue;
            double x = Mth.lerp(pt, e.xOld, e.getX());
            double y = Mth.lerp(pt, e.yOld, e.getY());
            double z = Mth.lerp(pt, e.zOld, e.getZ());
            AABB cube = NaroClient.lockedBox(e, extra, x, y, z);

            boolean near = NaroClient.distanceToBox(eye, cube) <= NaroClient.REACH
                    && NaroClient.distanceToBox(eye, e.getBoundingBox()) <= NaroClient.SERVER_LIMIT;
            addBox(out, cube, near ? RED_FILL : DIM_FILL, near ? RED_EDGE : DIM_EDGE, 0.025);
        }
    }

    private static void addTrapPreview(Minecraft mc, List<Box> out) {
        for (BlockPos pos : NaroTrap.pendingBlocks(mc)) {
            addBox(out, new AABB(pos).deflate(0.02), TRAP_FILL, TRAP_EDGE, 0.02);
        }
        BlockPos web = NaroTrap.pendingWeb(mc);
        if (web != null) {
            addBox(out, new AABB(web).deflate(0.1), WEB_FILL, WEB_EDGE, 0.02);
        }
    }

    /** Eine durchsichtige Füllung + 12 dünne Kanten als Boxen. */
    private static void addBox(List<Box> out, AABB b, float[] fill, float[] edge, double t) {
        out.add(new Box((float) b.minX, (float) b.minY, (float) b.minZ,
                (float) b.maxX, (float) b.maxY, (float) b.maxZ, fill[0], fill[1], fill[2], fill[3]));

        double[] xs = {b.minX, b.maxX - t};
        double[] ys = {b.minY, b.maxY - t};
        double[] zs = {b.minZ, b.maxZ - t};
        for (double y : ys) for (double z : zs) edgeBox(out, b.minX, y, z, b.maxX, y + t, z + t, edge);
        for (double x : xs) for (double z : zs) edgeBox(out, x, b.minY, z, x + t, b.maxY, z + t, edge);
        for (double x : xs) for (double y : ys) edgeBox(out, x, y, b.minZ, x + t, y + t, b.maxZ, edge);
    }

    private static void edgeBox(List<Box> out, double x0, double y0, double z0,
                                double x1, double y1, double z1, float[] c) {
        out.add(new Box((float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1,
                c[0], c[1], c[2], c[3]));
    }

    // ---------------------------------------------------------------- Zeichnen

    private static void renderAndDraw(LevelRenderContext context) {
        List<Box> list = boxes;
        if (list.isEmpty()) return;

        PoseStack matrices = context.poseStack();
        Vec3 camera = context.levelState().cameraRenderState.pos;

        matrices.pushPose();
        matrices.translate(-camera.x, -camera.y, -camera.z);

        buffer = new BufferBuilder(ALLOCATOR, PIPELINE.getVertexFormatMode(), PIPELINE.getVertexFormat());
        Matrix4fc pose = matrices.last().pose();
        for (Box b : list) {
            renderFilledBox(pose, buffer, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                    b.r(), b.g(), b.b(), b.a());
        }

        matrices.popPose();
        drawFilled(Minecraft.getInstance());
    }

    private static void renderFilledBox(Matrix4fc m, BufferBuilder buffer, float minX, float minY, float minZ,
                                        float maxX, float maxY, float maxZ,
                                        float red, float green, float blue, float alpha) {
        // Front
        buffer.addVertex(m, minX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, maxY, maxZ).setColor(red, green, blue, alpha);
        // Back
        buffer.addVertex(m, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, minZ).setColor(red, green, blue, alpha);
        // Left
        buffer.addVertex(m, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, maxY, minZ).setColor(red, green, blue, alpha);
        // Right
        buffer.addVertex(m, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, maxZ).setColor(red, green, blue, alpha);
        // Top
        buffer.addVertex(m, minX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, maxY, minZ).setColor(red, green, blue, alpha);
        // Bottom
        buffer.addVertex(m, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(m, minX, minY, maxZ).setColor(red, green, blue, alpha);
    }

    private static void drawFilled(Minecraft client) {
        MeshData builtBuffer = buffer.buildOrThrow();
        MeshData.DrawState drawParameters = builtBuffer.drawState();
        VertexFormat format = drawParameters.format();

        GpuBuffer vertices = upload(drawParameters, format, builtBuffer);
        draw(client, builtBuffer, drawParameters, vertices, format);

        vertexBuffer.rotate();
        buffer = null;
    }

    private static GpuBuffer upload(MeshData.DrawState drawParameters, VertexFormat format, MeshData builtBuffer) {
        int vertexBufferSize = drawParameters.vertexCount() * format.getVertexSize();

        if (vertexBuffer == null || vertexBuffer.size() < vertexBufferSize) {
            if (vertexBuffer != null) {
                vertexBuffer.close();
            }
            vertexBuffer = new MappableRingBuffer(() -> NaroClient.MOD_ID + " box vertices",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, vertexBufferSize);
        }

        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
        try (GpuBuffer.MappedView mappedView = commandEncoder.mapBuffer(
                vertexBuffer.currentBuffer().slice(0, builtBuffer.vertexBuffer().remaining()), false, true)) {
            MemoryUtil.memCopy(builtBuffer.vertexBuffer(), mappedView.data());
        }
        return vertexBuffer.currentBuffer();
    }

    private static void draw(Minecraft client, MeshData builtBuffer, MeshData.DrawState drawParameters,
                             GpuBuffer vertices, VertexFormat format) {
        GpuBuffer indices;
        VertexFormat.IndexType indexType;

        if (PIPELINE.getVertexFormatMode() == VertexFormat.Mode.QUADS) {
            builtBuffer.sortQuads(ALLOCATOR, RenderSystem.getProjectionType().vertexSorting());
            indices = PIPELINE.getVertexFormat().uploadImmediateIndexBuffer(builtBuffer.indexBuffer());
            indexType = builtBuffer.drawState().indexType();
        } else {
            RenderSystem.AutoStorageIndexBuffer shapeIndexBuffer = RenderSystem.getSequentialBuffer(PIPELINE.getVertexFormatMode());
            indices = shapeIndexBuffer.getBuffer(drawParameters.indexCount());
            indexType = shapeIndexBuffer.type();
        }

        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrix(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
        try (RenderPass renderPass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(() -> NaroClient.MOD_ID + " box rendering",
                        client.getMainRenderTarget().getColorTextureView(), OptionalInt.empty(),
                        client.getMainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
            renderPass.setPipeline(PIPELINE);

            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", dynamicTransforms);

            renderPass.setVertexBuffer(0, vertices);
            renderPass.setIndexBuffer(indices, indexType);
            renderPass.drawIndexed(0, 0, drawParameters.indexCount(), 1);
        }

        builtBuffer.close();
    }

    private NaroRender() {}
}
