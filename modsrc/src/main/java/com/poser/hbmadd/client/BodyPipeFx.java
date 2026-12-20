package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 蒸汽爆炸时从反应堆主体底部向上抽出的通道管（客户端渲染）。
 *
 * <p>每根柱芯（1 格 4 根，位置与顶盖上的 4 个通道口完全对齐）从柱体底部 +0.5 格开始，
 * 沿柱体向上延伸 (柱顶面到起点距离) + 0.8~1.4 格（默认 4 格柱高时就是 3.5+(0.8~1.4) 再加柱芯底块那 1 格），
 * 整根管在堆体内部带 S 形弯曲，露在堆顶上面的管头也是歪的。
 * 爆炸后 0.55~0.8 秒内从底向上快速抽出（前段瞬间破顶，后段慢慢探出最后 0.8~1.4 格）。</p>
 */
public final class BodyPipeFx {

    private static final ResourceLocation ATLAS = TextureMap.LOCATION_BLOCKS_TEXTURE;
    private static final int SEGS = 6;
    private static final int SIDES = 4;
    private static final float R_BASE = 0.1125F; // 管径同样 ×1.5（0.075 → 0.1125）
    private static final float R_TIP = 0.093F;

    private static final class Burst {
        final int dim;
        final int height;
        final int[] cores;
        final double cx, cz;
        long age;

        Burst(int dim, int height, int[] cores, double cx, double cz, long age) {
            this.dim = dim;
            this.height = height;
            this.cores = cores;
            this.cx = cx;
            this.cz = cz;
            this.age = age;
        }
    }

    private static final List<Burst> BURSTS = new ArrayList<Burst>();

    private BodyPipeFx() {
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.register(new BodyPipeFx());
    }

    /** 网络包入口：切回客户端主线程；同一片反应堆重复收到只更新时间，不重复建管道。 */
    public static void add(final int height, final int[] cores, final int elapsed) {
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.world == null) return;
                int dim = mc.world.provider.getDimension();
                double cx = 0.0D, cz = 0.0D;
                int n = cores.length / 3;
                for (int i = 0; i < n; i++) {
                    cx += cores[i * 3] + 0.5D;
                    cz += cores[i * 3 + 2] + 0.5D;
                }
                cx /= n;
                cz /= n;
                for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext(); ) {
                    Burst b = it.next();
                    if (b.dim == dim && Math.abs(b.cx - cx) < 3.0D && Math.abs(b.cz - cz) < 3.0D) {
                        if (java.util.Arrays.equals(b.cores, cores) && b.height == height) {
                            b.age = Math.max(b.age, Math.max(0, elapsed));
                            return;
                        }
                        // 同一片位置重新建了另一座反应堆再炸：丢掉旧的柱芯名单，按新的柱芯画
                        it.remove();
                    }
                }
                BURSTS.add(new Burst(dim, height, cores, cx, cz, Math.max(0, elapsed)));
            }
        });
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BURSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) {
            BURSTS.clear();
            return;
        }
        int dim = mc.world.provider.getDimension();
        for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext(); ) {
            Burst b = it.next();
            if (b.dim != dim) continue;
            if (b.age < 1000000L) b.age++;
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (BURSTS.isEmpty()) return;
        try {
            render(event);
        } catch (Throwable t) {
            if (com.poser.hbmadd.HbmAdd.LOG != null) {
                com.poser.hbmadd.HbmAdd.LOG.error("hbmadd body pipe render error", t);
            }
        }
    }

    private void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.getRenderViewEntity() == null) return;
        int dim = mc.world.provider.getDimension();
        boolean any = false;
        for (Burst b : BURSTS) {
            if (b.dim == dim) { any = true; break; }
        }
        if (!any) return;

        CoverRenderer.initSprites();
        TextureAtlasSprite pipe = CoverRenderer.pipe;
        if (pipe == null) return;

        Entity view = mc.getRenderViewEntity();
        float pt = event.getPartialTicks();
        double vx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double vy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double vz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        mc.getTextureManager().bindTexture(ATLAS);
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GlStateManager.disableCull();

            int packed = (240 << 20) | (240 << 4);
            int lightU = packed & 0xFFFF;
            int lightV = (packed >> 16) & 0xFFFF;

            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
            for (Burst b : BURSTS) {
                if (b.dim != dim) continue;
                if (Math.abs(b.cx - vx) > 320.0D || Math.abs(b.cz - vz) > 320.0D) continue;
                drawBurst(buf, b, vx, vy, vz, pt, pipe, lightU, lightV, mc);
            }
            tess.draw();
        } finally {
            GlStateManager.enableCull();
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GlStateManager.disableBlend();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }

    private static void drawBurst(BufferBuilder buf, Burst b, double vx, double vy, double vz,
                                  float pt, TextureAtlasSprite sprite, int lightU, int lightV, Minecraft mc) {
        // 直接把顶点算成相对摄像机的世界坐标（tess.draw 在最外层统一提交，
        // 在这里 push/translate/pop 不会作用于后面才提交的顶点，会导致管子粘在视野上）
        {
            float age = b.age + pt;
            int n = b.cores.length / 3;
            for (int ci = 0; ci < n; ci++) {
                int coreX = b.cores[ci * 3];
                int coreY = b.cores[ci * 3 + 1];
                int coreZ = b.cores[ci * 3 + 2];
                long hc = hash(coreX * 31 + 7, coreZ * 17 + 3);
                double rDelay = ((hc >>> 5) & 0xFF) / 255.0D;
                double rDur = ((hc >>> 21) & 0xFF) / 255.0D;
                // 0.01~0.06s 延迟 + 0.55~0.8s 生长，power 6 缓出：破顶瞬间就探出来
                double u = (age / 20.0D - (0.01D + 0.06D * rDelay)) / (0.55D + 0.25D * rDur);
                if (u <= 0.0D) continue;
                if (u > 1.0D) u = 1.0D;
                double g = 1.0D - Math.pow(1.0D - u, 6.0D);
                if (g <= 0.002D) continue;

                BlockPos lp = new BlockPos(coreX, coreY + b.height, coreZ);
                float light = mc.world.getLightBrightness(lp);
                // 每根柱子的亮度也带一点自己的偏差（和顶盖/残管的明暗风格一致）
                light *= 0.9F + 0.16F * (float) (((hc >>> 40) & 0xFF) / 255.0D);
                light = Math.max(0.12F, Math.min(1.0F, light));
                int base = Math.max(70, Math.min(245, Math.round(light * 210.0F)));

                double lx = coreX + 0.5D - vx;
                double lz = coreZ + 0.5D - vz;
                double startY = coreY + 0.5D - vy; // 柱体底部向上 0.5 格（再减去摄像机 Y）
                double spanToTop = b.height + 0.5D; // 起点到堆顶面 (core + height + 1) 的距离
                double[] sub = {-0.25D, 0.25D};
                for (int k = 0; k < 4; k++) {
                    double pox = sub[k & 1];
                    double poz = sub[k >> 1];
                    long h = hash(coreX * 31 + 7 + k * 137, coreZ * 17 + 3 + k * 251);
                    double r1 = ((h >>> 3) & 0xFF) / 255.0D;
                    double r2 = ((h >>> 19) & 0xFF) / 255.0D;
                    double r3 = ((h >>> 43) & 0xFF) / 255.0D;
                    double r4 = ((h >>> 11) & 0xFF) / 255.0D;
                    // 总长度 = 起点到堆顶面的距离 + (0.8 ~ 1.4) 格：管头露在堆顶上方 0.8~1.4 格
                    double len = spanToTop + 0.8D + 0.6D * r1;
                    double amp = 0.14D + 0.14D * r2; // 堆体内部也带 S 形弯曲
                    double az = r3 * Math.PI * 2.0D;
                    double dx = Math.cos(az);
                    double dz = Math.sin(az);
                    double px = -dz;
                    double pz = dx;
                    double ph = r4 * Math.PI * 2.0D;
                    float[][] pts = new float[SEGS + 1][3];
                    for (int i = 0; i <= SEGS; i++) {
                        double s = i / (double) SEGS;
                        double env = smooth(Math.min(1.0D, s * 4.0D));
                        double b1 = Math.sin(Math.PI * s * 1.15D);
                        double b2 = 0.55D * (Math.sin(Math.PI * s * 2.8D + ph) - Math.sin(ph));
                        double o1 = amp * env * b1;
                        double o2 = amp * env * b2;
                        pts[i][0] = (float) (lx + pox + dx * o1 + px * o2);
                        pts[i][1] = (float) (startY + len * s * g);
                        pts[i][2] = (float) (lz + poz + dz * o1 + pz * o2);
                    }
                    drawBentPipe(buf, pts, sprite, base, lightU, lightV);
                }
            }
        }
    }

    /** 沿折线扫出的 4 面弯管：相邻采样点共用同一圈截面，弯曲处不会断开。 */
    private static void drawBentPipe(BufferBuilder buf, float[][] pts, TextureAtlasSprite sprite,
                                     int base, int lightU, int lightV) {
        float u0 = sprite.getMinU(), u1 = sprite.getMaxU();
        float v0 = sprite.getMinV(), v1 = sprite.getMaxV();
        float[][] prev = null;
        for (int i = 0; i < pts.length; i++) {
            int ia = Math.max(0, i - 1);
            int ib = Math.min(pts.length - 1, i + 1);
            double tx = pts[ib][0] - pts[ia][0];
            double ty = pts[ib][1] - pts[ia][1];
            double tz = pts[ib][2] - pts[ia][2];
            double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1.0E-6D) {
                if (prev != null) continue;
                tl = 1.0D;
            }
            tx /= tl; ty /= tl; tz /= tl;
            double ux = 0.0D, uy = 1.0D, uz = 0.0D;
            if (Math.abs(ty) > 0.95D) {
                ux = 1.0D; uy = 0.0D; uz = 0.0D;
            }
            double sx = ty * uz - tz * uy;
            double sy = tz * ux - tx * uz;
            double sz = tx * uy - ty * ux;
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1.0E-6D) {
                if (prev != null) continue;
                sl = 1.0D;
            }
            sx /= sl; sy /= sl; sz /= sl;
            double bx = sy * tz - sz * ty;
            double by = sz * tx - sx * tz;
            double bz = sx * ty - sy * tx;

            double rad = R_BASE + (R_TIP - R_BASE) * (i / (double) (pts.length - 1));
            float[][] ring = new float[SIDES][3];
            for (int j = 0; j < SIDES; j++) {
                double ang = Math.PI * 0.5D * j;
                double ca = Math.cos(ang);
                double sa = Math.sin(ang);
                ring[j][0] = (float) (pts[i][0] + (sx * ca + bx * sa) * rad);
                ring[j][1] = (float) (pts[i][1] + (sy * ca + by * sa) * rad);
                ring[j][2] = (float) (pts[i][2] + (sz * ca + bz * sa) * rad);
            }
            if (prev != null) {
                for (int j = 0; j < SIDES; j++) {
                    int j2 = (j + 1) % SIDES;
                    int col = (j % 2 == 0) ? base : Math.max(40, (int) (base * 0.72F));
                    quad(buf, prev[j], ring[j], ring[j2], prev[j2], u0, u1, v0, v1, lightU, lightV, col);
                }
            }
            prev = ring;
        }
    }

    private static void quad(BufferBuilder buf, float[] a, float[] b, float[] c, float[] d,
                             float u0, float u1, float v0, float v1,
                             int lightU, int lightV, int col) {
        buf.pos(a[0], a[1], a[2]).tex(u0, v1).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(b[0], b[1], b[2]).tex(u0, v0).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(c[0], c[1], c[2]).tex(u1, v0).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(d[0], d[1], d[2]).tex(u1, v1).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
    }

    private static double smooth(double x) {
        double c = Math.max(0.0D, Math.min(1.0D, x));
        return c * c * (3.0D - 2.0D * c);
    }

    private static long hash(int a, int b) {
        long h = ((long) a << 32) ^ (b & 0xFFFFFFFFL);
        h += 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}