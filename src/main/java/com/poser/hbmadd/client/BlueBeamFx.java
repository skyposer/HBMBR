package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * RBMK 熔毁后堆芯开口上方的蓝色辐射光柱。
 * 用多层同心圆柱壳（顶点色平滑渐变 + 加色混合）模拟体积光，不依赖朝向摄像机的平面贴图。
 */
public final class BlueBeamFx {

    private static final class Beam {
        final double x, y, z;
        final int dim;
        int age;
        int duration;

        Beam(double x, double y, double z, int dim, int duration) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.dim = dim;
            this.duration = Math.max(1, duration);
        }
    }

    private static final List<Beam> BEAMS = new ArrayList<Beam>();

    private BlueBeamFx() {
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.register(new BlueBeamFx());
    }

    /** 网络包入口：切回客户端主线程；同一位置重复收到只刷新剩余时间，不叠出多根。 */
    public static void add(final double x, final double y, final double z, final int duration) {
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                Minecraft mc = Minecraft.getMinecraft();
                int dim = mc.world == null ? 0 : mc.world.provider.getDimension();
                for (Beam b : BEAMS) {
                    if (b.dim == dim && Math.abs(b.x - x) < 1.5D && Math.abs(b.y - y) < 1.5D
                            && Math.abs(b.z - z) < 1.5D) {
                        b.duration = Math.max(b.duration, b.age + Math.max(1, duration));
                        return;
                    }
                }
                BEAMS.add(new Beam(x, y, z, dim, duration));
            }
        });
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BEAMS.isEmpty()) return;
        for (Iterator<Beam> it = BEAMS.iterator(); it.hasNext(); ) {
            Beam b = it.next();
            b.age++;
            if (b.age >= b.duration) it.remove();
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (BEAMS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.getRenderViewEntity() == null) return;
        int dim = mc.world.provider.getDimension();
        boolean any = false;
        for (Beam b : BEAMS) {
            if (b.dim == dim) { any = true; break; }
        }
        if (!any) return;

        Entity view = mc.getRenderViewEntity();
        double vx = view.lastTickPosX + (view.posX - view.lastTickPosX) * event.getPartialTicks();
        double vy = view.lastTickPosY + (view.posY - view.lastTickPosY) * event.getPartialTicks();
        double vz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * event.getPartialTicks();

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableTexture2D();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GlStateManager.depthMask(false);

            // 体积光柱：16 层同心圆柱壳（纯圆柱，上下等粗），距堆顶 5 格内不画，往上渐显后再渐隐
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (Beam b : BEAMS) {
                if (b.dim != dim) continue;
                float partial = event.getPartialTicks();
                float age = b.age + partial;
                // 生成过程 1 秒（20 tick）：先在堆顶上方立起一根极细的线（此时完全透明），
                // 随后一边把半径从细线扩到目标半径，一边平滑显现
                float grow = Math.max(0.0F, Math.min(1.0F, age / 20.0F));
                float growS = grow * grow * (3.0F - 2.0F * grow);
                float fadeIn = growS;
                float radiusScale = 0.015F + 0.985F * growS;
                // 最后一分钟（1200 tick）用 smoothstep 平滑淡出到 0
                float fadeOutX = Math.max(0.0F, Math.min(1.0F, (b.duration - age) / 1200.0F));
                float fadeOut = fadeOutX * fadeOutX * (3.0F - 2.0F * fadeOutX);
                float life = Math.max(0.0F, Math.min(1.0F, fadeIn * fadeOut));
                if (life <= 0.001F) continue;
                float pulse = 0.92F + 0.08F * (float) Math.sin(age * 0.21D);
                drawVolumetricColumn(buf, b.x - vx, b.y - vy, b.z - vz, age, life * pulse, radiusScale);
            }
            tess.draw();
        } finally {
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableTexture2D();
            GlStateManager.enableLighting();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.popMatrix();
        }
    }

    private static final int SHELLS = 16;
    private static final int SIDES = 20;
    private static final int RINGS = 14;
    /** 光柱在反应堆顶上方留空的格数 */
    private static final float BEAM_BOTTOM_GAP = 5.0F;
    /** 光柱从开始出现到顶端的可见高度（格） */
    private static final float BEAM_HEIGHT = 110.0F;
    private static final float RADIUS_BOTTOM = 4.8F;
    private static final float RADIUS_TOP = 1.05F;
    /** 横向透明度从边缘到中心平滑增加，中心峰值不透明度约 50% */
    private static final float SHELL_ALPHA_UNIT = computeShellAlphaUnit();

    private static float computeShellAlphaUnit() {
        float sum = 0.0F;
        for (int s = 0; s < SHELLS; s++) {
            float u = s / (float) (SHELLS - 1);
            sum += 0.35F + 0.65F * (float) Math.pow(u, 0.8);
        }
        return 0.35F / Math.max(0.001F, sum);
    }

    /**
     * 3D 体积光柱：底部从堆顶上方 5 格处开始、alpha 为 0，向上约 12 格平滑渐显；
     * 光柱为上下等粗的纯圆柱，半径固定 4.8 格（直径约等于 9 格宽的反应堆），不做上窄下宽的圆台收窄；
     * 16 层同心圆柱壳由外到内半径和颜色平滑过渡，中心不透明度约 50%，
     * 约 70% 半径处约 20%，边缘自然淡出到 0，没有分层色带。
     * radiusScale：生成动画的半径倍率（从 ~0 的细线扩到 1.0）。
     */
    private static void drawVolumetricColumn(BufferBuilder buf, double cx, double baseY, double cz,
                                             float age, float intensity, float radiusScale) {
        float startY = (float) baseY + BEAM_BOTTOM_GAP;
        for (int s = 0; s < SHELLS; s++) {
            float u = s / (float) (SHELLS - 1);
            float shellAlpha = SHELL_ALPHA_UNIT * (0.35F + 0.65F * (float) Math.pow(u, 0.8));
            float r = 28.0F + (206.0F - 28.0F) * (float) Math.pow(u, 1.1);
            float g = 104.0F + (236.0F - 104.0F) * u;
            float bl = 255.0F;

            for (int j = 0; j < RINGS; j++) {
                float t0 = j / (float) RINGS;
                float t1 = (j + 1) / (float) RINGS;
                float a0 = shellAlpha * verticalProfile(t0) * intensity;
                float a1 = shellAlpha * verticalProfile(t1) * intensity;
                if (a0 <= 0.0004F && a1 <= 0.0004F) continue;

                float y0 = startY + BEAM_HEIGHT * t0;
                float y1 = startY + BEAM_HEIGHT * t1;

                // 纯圆柱：从下到上半径保持不变（乘以生成动画的半径倍率）
                float rb0 = radiusAt(t0) * radiusScale, rb1 = radiusAt(t1) * radiusScale;
                // 随着高度轻微摆动
                double ox0 = Math.sin(age * 0.07D + t0 * 2.3D) * 0.22D * t0;
                double oz0 = Math.cos(age * 0.09D + t0 * 1.9D) * 0.22D * t0;
                double ox1 = Math.sin(age * 0.07D + t1 * 2.3D) * 0.22D * t1;
                double oz1 = Math.cos(age * 0.09D + t1 * 1.9D) * 0.22D * t1;

                for (int i = 0; i < SIDES; i++) {
                    double th0 = Math.PI * 2.0D * i / SIDES;
                    double th1 = Math.PI * 2.0D * (i + 1) / SIDES;
                    double c0 = Math.cos(th0), s0 = Math.sin(th0);
                    double c1 = Math.cos(th1), s1 = Math.sin(th1);

                    float x00 = (float) (cx + ox0 + c0 * rb0);
                    float z00 = (float) (cz + oz0 + s0 * rb0);
                    float x01 = (float) (cx + ox0 + c1 * rb0);
                    float z01 = (float) (cz + oz0 + s1 * rb0);
                    float x10 = (float) (cx + ox1 + c0 * rb1);
                    float z10 = (float) (cz + oz1 + s0 * rb1);
                    float x11 = (float) (cx + ox1 + c1 * rb1);
                    float z11 = (float) (cz + oz1 + s1 * rb1);

                    int alpha0 = Math.max(0, Math.min(255, Math.round(a0 * 255.0F)));
                    int alpha1 = Math.max(0, Math.min(255, Math.round(a1 * 255.0F)));
                    int ri = Math.round(r), gi = Math.round(g), bi = Math.round(bl);

                    buf.pos(x00, y0, z00).color(ri, gi, bi, alpha0).endVertex();
                    buf.pos(x01, y0, z01).color(ri, gi, bi, alpha0).endVertex();
                    buf.pos(x11, y1, z11).color(ri, gi, bi, alpha1).endVertex();
                    buf.pos(x10, y1, z10).color(ri, gi, bi, alpha1).endVertex();
                }
            }
        }
    }

    private static float radiusAt(float t) {
        // 纯圆柱：上下半径一致，直径约 9.6 格（≈反应堆 9 格宽度），不再向上收窄
        return RADIUS_BOTTOM;
    }

    /**
     * 竖向透明度曲线：t=0（距堆顶 5 格处）完全透明，
     * 前 22% 高度（约 24 格）平滑渐显，之后缓慢衰减到顶端 0。
     */
    private static float verticalProfile(float t) {
        float tt = Math.max(0.0F, Math.min(1.0F, t));
        float fin = Math.min(1.0F, tt / 0.22F);
        fin = fin * fin * (3.0F - 2.0F * fin);
        float inv = 1.0F - tt;
        float fout = (float) Math.pow(inv, 1.15D);
        return fin * fout;
    }
}
