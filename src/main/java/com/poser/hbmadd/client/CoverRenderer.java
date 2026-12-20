package com.poser.hbmadd.client;

import com.poser.hbmadd.HbmAdd;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;

/**
 * 盖板的绘制工具 + 跳动高度表。
 * 盖板方块本体不画模型，全部由 TileEntityLidPlate 的 BER 调这里的 drawPlateAt() 绘制：
 * 顶面 rbmk_lid_plate / 四个侧面 rbmk_lid_side / 底面 rbmk_lid_bottom。
 */
public class CoverRenderer {

    private static final ResourceLocation ATLAS = TextureMap.LOCATION_BLOCKS_TEXTURE;
    private static final ResourceLocation GRID_TEX = new ResourceLocation("hbmadd", "blocks/rbmk_lid_plate");
    private static final ResourceLocation SIDE_TEX = new ResourceLocation("hbmadd", "blocks/rbmk_lid_side");
    private static final ResourceLocation BOTTOM_TEX = new ResourceLocation("hbmadd", "blocks/rbmk_lid_bottom");
    private static final ResourceLocation SHIELD_TEX = new ResourceLocation("hbmadd", "blocks/rbmk_shield_plate");
    /** 直接使用 HBM 的 RBMK 石墨式反应堆残骸方块贴图（tile.pribris 的 rbmk_debris） */
    private static final ResourceLocation HBM_DEBRIS_TEX = new ResourceLocation("hbm", "blocks/rbmk/rbmk_debris");
    /** 顶盖下面挂着的断裂通道残管 */
    private static final ResourceLocation PIPE_TEX = new ResourceLocation("hbmadd", "blocks/rbmk_lid_pipe");

    /** 跳动高度：键是盖板位置坐标 */
    public static final Map<BlockPos, Double> JUMPS = new HashMap<>();
    /** 当前跳起的是顶盖 4 个通道区域中的哪一个（0..3，-1 = 整块） */
    public static final Map<BlockPos, Integer> PARTS = new HashMap<>();
    /** 已经炸飞的顶盖位置（收到 NaN 后标记），不再画静态盖板 */
    public static final java.util.Set<BlockPos> REMOVED = new java.util.HashSet<>();
    private static net.minecraft.world.World lastWorld = null;

    public static TextureAtlasSprite top;
    public static TextureAtlasSprite side;
    public static TextureAtlasSprite bottom;
    public static TextureAtlasSprite shield;
    public static TextureAtlasSprite pipe;

    private static boolean tried = false;

    @SubscribeEvent
    public void onTextureStitch(TextureStitchEvent.Pre event) {
        event.getMap().registerSprite(GRID_TEX);
        event.getMap().registerSprite(SIDE_TEX);
        event.getMap().registerSprite(BOTTOM_TEX);
        event.getMap().registerSprite(SHIELD_TEX);
        event.getMap().registerSprite(HBM_DEBRIS_TEX);
        event.getMap().registerSprite(PIPE_TEX);
    }

    @SubscribeEvent
    public void onTextureStitched(TextureStitchEvent.Post event) {
        tried = false;
        top = null;
        side = null;
        bottom = null;
        shield = null;
        pipe = null;
    }

    public static void initSprites() {
        if (tried) return;
        tried = true;
        Minecraft mc = Minecraft.getMinecraft();
        top = mc.getTextureMapBlocks().getAtlasSprite(GRID_TEX.toString());
        side = mc.getTextureMapBlocks().getAtlasSprite(SIDE_TEX.toString());
        bottom = mc.getTextureMapBlocks().getAtlasSprite(BOTTOM_TEX.toString());
        shield = mc.getTextureMapBlocks().getAtlasSprite(HBM_DEBRIS_TEX.toString());
        if (shield == null || "missingno".equals(shield.getIconName())) {
            shield = mc.getTextureMapBlocks().getAtlasSprite(SHIELD_TEX.toString());
        }
        if (side == null || "missingno".equals(side.getIconName())) side = top;
        if (bottom == null || "missingno".equals(bottom.getIconName())) bottom = top;
        if (shield == null || "missingno".equals(shield.getIconName())) shield = side;
        pipe = mc.getTextureMapBlocks().getAtlasSprite(PIPE_TEX.toString());
        if (pipe == null || "missingno".equals(pipe.getIconName())) pipe = side;
    }


    @SubscribeEvent
    public void onRenderWorldLast(net.minecraftforge.client.event.RenderWorldLastEvent event) {
        try {
            render(event);
        } catch (Throwable t) {
            if (HbmAdd.LOG != null) HbmAdd.LOG.error("hbmadd lid render error", t);
        }
    }

    private void render(net.minecraftforge.client.event.RenderWorldLastEvent event) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null) return;
        if (mc.getRenderViewEntity() == null) return;
        initSprites();
        if (top == null) return;

        net.minecraft.entity.Entity view = mc.getRenderViewEntity();
        double vx = view.lastTickPosX + (view.posX - view.lastTickPosX) * event.getPartialTicks();
        double vy = view.lastTickPosY + (view.posY - view.lastTickPosY) * event.getPartialTicks();
        double vz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * event.getPartialTicks();

        if (mc.world != lastWorld) {
            lastWorld = mc.world;
            JUMPS.clear();
            PARTS.clear();
            REMOVED.clear();
            // 切世界时把顶盖碰撞体积的跳动偏移也清掉，避免上个世界残留
            com.poser.hbmadd.rbmk.LidJump.OFFSETS.clear();
        }

        int height = com.hbm.tileentity.machine.rbmk.RBMKDials.getColumnHeight(mc.world);
        java.util.Set<Long> staticCells = new java.util.HashSet<>();
        int outlineY = 0;
        float outlineLight = 0.1F;
        java.util.List<net.minecraft.tileentity.TileEntity> tes =
                new java.util.ArrayList<>(mc.world.loadedTileEntityList);
        for (net.minecraft.tileentity.TileEntity te : tes) {
            if (!(te instanceof com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase)) continue;
            net.minecraft.util.math.BlockPos p = te.getPos();
            if (mc.player.getDistanceSq(p) > 128 * 128) continue;
            // 只认真柱芯（meta >= 12），虚拟柱体上就算有残留 TE 也不算
            net.minecraft.block.state.IBlockState cs = mc.world.getBlockState(p);
            if (!(cs.getBlock() instanceof com.hbm.blocks.machine.rbmk.RBMKBase)) continue;
            if (cs.getBlock().getMetaFromState(cs) < 12) continue;
            // 柱芯上面 height 格是柱顶方块；顶盖位置在它上面那一格（core + height + 1）
            net.minecraft.util.math.BlockPos lidPos = p.up(height + 1);
            net.minecraft.block.state.IBlockState ls = mc.world.getBlockState(lidPos);
            boolean physical = ls.getBlock() instanceof com.poser.hbmadd.block.BlockLidPlate;
            // 物理盖板方块平时（show=false）走方块模型，不在这里重复画
            if (physical && !ls.getValue(com.poser.hbmadd.block.BlockLidPlate.SHOW)) continue;
            // 已经被炸飞的顶盖不再画静态模型
            if (!physical && REMOVED.contains(lidPos)) continue;

            Double jj = JUMPS.get(lidPos);
            double jump = jj == null ? 0.0D : jj;
            Integer pp = PARTS.get(lidPos);
            int part = pp == null ? -1 : pp.intValue();

            org.lwjgl.opengl.GL11.glPushMatrix();
            try {
                org.lwjgl.opengl.GL11.glTranslated(lidPos.getX() - vx, lidPos.getY() - vy,
                        lidPos.getZ() - vz);
                // 按周围一圈的亮度决定这一块盖板的明暗：中心 + 四邻 + 四角加权，并带每块自己的轻微偏差
                float light = sampleCellLight(mc.world,
                        lidPos.getX() + 0.5D, lidPos.getY() + 1.0D, lidPos.getZ() + 0.5D,
                        ((long) lidPos.getX() << 32) ^ (lidPos.getZ() & 0xFFFFFFFFL));
                drawLidAt(light, jump, part);
                staticCells.add(cellKey(lidPos.getX() * 2, lidPos.getZ() * 2));
                outlineY = lidPos.getY();
                outlineLight = Math.max(outlineLight, light);
            } finally {
                org.lwjgl.opengl.GL11.glPopMatrix();
            }
        }

        // 整个反应堆顶盖整体外围描一圈（按所有盖板组成的形状求外边界）
        if (!staticCells.isEmpty()) {
            org.lwjgl.opengl.GL11.glPushMatrix();
            try {
                org.lwjgl.opengl.GL11.glTranslated(-vx, outlineY + 1.006D - vy, -vz);
                drawOutlineLocal(staticCells, 0.0F, outlineLight);
            } finally {
                org.lwjgl.opengl.GL11.glPopMatrix();
            }
        }

        // 飞行中的顶盖实体：和静态顶盖用同一条已验证的贴图绘制路径（drawPlateAt），
        // 不再走实体渲染阶段，彻底避免那边 GL 状态下发丢贴图变白块。
        for (net.minecraft.entity.Entity e : new java.util.ArrayList<>(mc.world.loadedEntityList)) {
            if (!(e instanceof com.poser.hbmadd.entity.EntityRBMKCap)) continue;
            com.poser.hbmadd.entity.EntityRBMKCap cap = (com.poser.hbmadd.entity.EntityRBMKCap) e;
            java.util.List<int[]> cells = com.poser.hbmadd.rbmk.CapLayout.decode(cap.layout());
            if (cells.isEmpty()) continue;
            if (mc.player.getDistanceSq(e.posX, e.posY, e.posZ) > 192 * 192) continue;

            float pt = event.getPartialTicks();
            double ex = e.lastTickPosX + (e.posX - e.lastTickPosX) * pt;
            double ey = e.lastTickPosY + (e.posY - e.lastTickPosY) * pt;
            double ez = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt;
            float yaw = e.prevRotationYaw + (e.rotationYaw - e.prevRotationYaw) * pt;
            float pitch = e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * pt;
            boolean still = cap.isSettled() || cap.isResting();
            float wobble = still ? 0.0F
                    : (float) Math.sin((e.ticksExisted + pt) * 0.30F) * 0.045F;
            // 顶盖亮度跟随世界光照：黑暗处变暗，灯光/太阳下变亮
            float light = Math.max(0.1F, mc.world.getLightBrightness(new net.minecraft.util.math.BlockPos(
                    Math.floor(ex), Math.floor(ey), Math.floor(ez))));

            drawFlyingPlate(cells, ex - vx, ey - vy, ez - vz, yaw, pitch, wobble,
                    light, mc.world, ex, ey, ez);
        }
    }

    /**
     * 飞行中的整块顶盖：参考 YSB-NOYB/HBMZZ-MOD 的 RenderRbmkLid，
     * 所有格子拼进同一个 POSITION_TEX_LMAP_COLOR buffer、一次 tess.draw()，
     * 显式绑定方块图集并写入顶点 texture/lmap/color，避免任何格子回退成无贴图白块。
     */
    private static void drawFlyingPlate(java.util.List<int[]> cells, double px, double py, double pz,
                                        float yaw, float pitch, float wobble, float light,
                                        World world, double worldX, double worldY, double worldZ) {
        initSprites();
        if (top == null) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(ATLAS);

        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);

        GlStateManager.translate(px, py, pz);
        GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(pitch, 1.0F, 0.0F, 0.0F);

        // 使用满亮 lightmap，把逐格采样出的明暗通过顶点颜色写进去（和静态盖板 GlStateManager.color 等效）
        int packed = (240 << 20) | (240 << 4);
        int lightU = packed & 0xFFFF;
        int lightV = (packed >> 16) & 0xFFFF;
        float sumLight = 0.0F;
        int count = 0;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosYaw = Math.cos(yawRad), sinYaw = Math.sin(yawRad);
        double cosPitch = Math.cos(pitchRad), sinPitch = Math.sin(pitchRad);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        for (int[] cell : cells) {
            float dx = cell[0] / 2.0F;
            float dz = cell[1] / 2.0F;
            // 第三个字段是抬升量（1/16 格）：保留动画起飞时一部分通道顶盖高出来的状态
            float lift = cell.length >= 3 ? cell[2] / 16.0F : 0.0F;
            // 把这一块的中心按顶盖当前姿态转回世界坐标，采样它周围的实际亮度
            double lx = dx + 0.5D;
            double ly = wobble + lift + 0.5D;
            double lz = dz + 0.5D;
            double ryX = lx;
            double ryY = ly * cosPitch - lz * sinPitch;
            double ryZ = ly * sinPitch + lz * cosPitch;
            double wx = worldX + ryX * cosYaw + ryZ * sinYaw;
            double wy = worldY + ryY;
            double wz = worldZ - ryX * sinYaw + ryZ * cosYaw;
            float cellLight = sampleCellLight(world, wx, wy, wz,
                    ((long) cell[0] << 32) ^ (cell[1] & 0xFFFFFFFFL));
            sumLight += cellLight;
            count++;
            int c = Math.max(0, Math.min(255, Math.round(cellLight * 255.0F)));
            float x0 = dx - 0.003F, y0 = wobble + lift - 0.003F, z0 = dz - 0.003F;
            float x1 = dx + 1.003F, y1 = wobble + lift + 1.003F, z1 = dz + 1.003F;
            quadFlyingFmt(buf, bottom, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, lightU, lightV, c);
            quadFlyingFmt(buf, top, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, lightU, lightV, c);
            quadFlyingFmt(buf, side, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, lightU, lightV, c);
            quadFlyingFmt(buf, side, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, lightU, lightV, c);
            quadFlyingFmt(buf, side, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, lightU, lightV, c);
            quadFlyingFmt(buf, side, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, lightU, lightV, c);
            // 每一个顶盖格自带一块 h=0.4 的扁屏蔽板：居中穿过该格，向四周扩出 0.5 格（2×2），
            // 并跟着该格一起抬升；使用非纯色 rbmk_shield_plate（HBM rbmk_debris 同款贴图）
            if (shield != null) {
                float slabX0 = dx - 0.5F, slabX1 = dx + 1.5F;
                float slabZ0 = dz - 0.5F, slabZ1 = dz + 1.5F;
                // 扁板位置以没有随机上下移动前的顶盖中心位置为基准，Y 轴统一，不跟随格子抬升；
                // X/Z 以该格原始位置为中心，向水平四个方向各延伸 0.5 格
                float slabY0 = wobble + 0.30F;
                float slabY1 = wobble + 0.70F;
                addCellShieldSlab(buf, shield, slabX0, slabX1, slabY0, slabY1, slabZ0, slabZ1,
                        lightU, lightV, c);
            }
        }
        // 每个通道盖子底下挂一根断掉的通道残管：长度 3~4 格，越靠顶盖边缘弯得越厉害
        if (pipe != null) {
            drawCapPipes(buf, cells, lightU, lightV, wobble, light);
        }
        tess.draw();

        // 飞行中的顶盖同样按整体形状外围描一圈（跟着整块板一起旋转；逐格按抬升量抬到对应顶面）
        java.util.Set<Long> capCells = new java.util.HashSet<>();
        java.util.Map<Long, Float> capLifts = new java.util.HashMap<>();
        for (int[] cell : cells) {
            long k = cellKey(cell[0], cell[1]);
            capCells.add(k);
            capLifts.put(k, cell.length >= 3 ? cell[2] / 16.0F : 0.0F);
        }
        float outlineLight = count > 0 ? sumLight / count : light;
        drawOutlineLocal(capCells, wobble + 1.006F, outlineLight, capLifts);

        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /**
     * 单个顶盖格自带的扁屏蔽板：尺寸 2×2×0.4，比顶盖格向四周各扩出 0.5 格。
     * 顶/底面拆成 2×2 个 1×1 贴图片，相邻格的同高板重叠部分 UV 对齐，避免 z-fighting。
     */
    private static void addCellShieldSlab(BufferBuilder buf, TextureAtlasSprite tex,
                                          float sx0, float sx1, float sy0, float sy1,
                                          float sz0, float sz1, int lightU, int lightV, int c) {
        for (int i = 0; i < 2; i++) {
            float xa = sx0 + i, xb = xa + 1.0F;
            for (int j = 0; j < 2; j++) {
                float za = sz0 + j, zb = za + 1.0F;
                quadFlyingFmt(buf, tex, xa, sy0, za, xb, sy0, za, xb, sy0, zb, xa, sy0, zb, lightU, lightV, c);
                quadFlyingFmt(buf, tex, xa, sy1, za, xa, sy1, zb, xb, sy1, zb, xb, sy1, za, lightU, lightV, c);
            }
            // 北 / 南侧面
            quadFlyingFmt(buf, tex, xa, sy0, sz0, xa, sy1, sz0, xb, sy1, sz0, xb, sy0, sz0, lightU, lightV, c);
            quadFlyingFmt(buf, tex, xb, sy0, sz1, xb, sy1, sz1, xa, sy1, sz1, xa, sy0, sz1, lightU, lightV, c);
        }
        for (int j = 0; j < 2; j++) {
            float za = sz0 + j, zb = za + 1.0F;
            // 西 / 东侧面
            quadFlyingFmt(buf, tex, sx0, sy0, zb, sx0, sy1, zb, sx0, sy1, za, sx0, sy0, za, lightU, lightV, c);
            quadFlyingFmt(buf, tex, sx1, sy0, za, sx1, sy1, za, sx1, sy1, zb, sx1, sy0, zb, lightU, lightV, c);
        }
    }

    /**
     * 整块顶盖下面挂着的通道残管。
     * 每格的 2×2 通道图案正下方各一根（一格 4 根），从图案中心往下伸 3~4 格。
     * 上段笔直垂下去，到 60%~75% 的位置一次性折断、下段整节歪向外侧（不做平滑过渡的弧线）；
     * 折角只看这一格离顶盖中心的距离：越靠中间越直（约 2°），越靠边缘歪得越狠（约 34°）。
     */
    private static void drawCapPipes(BufferBuilder buf, java.util.List<int[]> cells,
                                     int lightU, int lightV, float wobble, float light) {
        double radius = 1.0D;
        for (int[] c : cells) {
            double dx = c[0] / 2.0D;
            double dz = c[1] / 2.0D;
            radius = Math.max(radius, Math.max(Math.abs(dx), Math.abs(dz)));
        }
        int base = Math.max(70, Math.min(245, Math.round(light * 210.0F)));
        double[] sub = {-0.25D, 0.25D};
        for (int[] c : cells) {
            double dx = c[0] / 2.0D;
            double dz = c[1] / 2.0D;
            float lift = c.length >= 3 ? c[2] / 16.0F : 0.0F;
            double dist = Math.sqrt(dx * dx + dz * dz);
            double edge = Math.min(1.0D, dist / Math.max(0.001D, radius));
            double sy = wobble + lift;
            for (int k = 0; k < 4; k++) {
                double pox = sub[k & 1];
                double poz = sub[k >> 1];
                long h = hashCell(c[0] * 31 + 7 + k * 137, c[1] * 17 + 3 + k * 251);
                double r1 = ((h >>> 3) & 0xFF) / 255.0D;
                double r2 = ((h >>> 19) & 0xFF) / 255.0D;
                double r3 = ((h >>> 43) & 0xFF) / 255.0D;
                double len = 3.0D + r1;                                    // 3.0 ~ 4.0 格
                double kink = 0.60D + 0.15D * r2;                           // 折断点 60% ~ 75%
                double deg = 2.0D + 32.0D * Math.pow(edge, 1.6D);           // 中间 2° → 边缘 34°
                double cp = Math.cos(Math.toRadians(deg));
                double sp = Math.sin(Math.toRadians(deg));
                double px = dx + pox;
                double pz = dz + poz;
                double pd = Math.sqrt(px * px + pz * pz);
                double ox, oz;
                if (pd > 1.0E-4D) {
                    ox = px / pd;
                    oz = pz / pd;
                } else {
                    double d2 = Math.sqrt(pox * pox + poz * poz);
                    ox = pox / d2;
                    oz = poz / d2;
                }
                double az = (r3 - 0.5D) * 0.5D;                             // ±14° 方位差
                double ca = Math.cos(az), sa = Math.sin(az);
                double bx = ox * ca - oz * sa;
                double bz = ox * sa + oz * ca;
                double sx = dx + 0.5D + pox;
                double sz = dz + 0.5D + poz;
                double lower = len * (1.0D - kink);
                double[] p0 = new double[]{sx, sy, sz};
                double[] p1 = new double[]{sx, sy - len * kink, sz};
                double[] p2 = new double[]{sx + bx * sp * lower, sy - len * kink - cp * lower, sz + bz * sp * lower};
                // 残管管径扩大到原来的 1.5 倍（0.075/0.062 → 0.1125/0.093）
                pipeSegment(buf, p0, p1, 0.075D * 1.5D, lightU, lightV, base);
                pipeSegment(buf, p1, p2, 0.062D * 1.5D, lightU, lightV, Math.max(40, (int) (base * 0.88F)));
            }
        }
    }

    private static void pipeSegment(BufferBuilder buf, double[] a, double[] b, double r,
                                    int lightU, int lightV, int c) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-5D) return;
        dx /= len; dy /= len; dz /= len;
        double ux = 0.0D, uy = 1.0D, uz = 0.0D;
        if (Math.abs(dy) > 0.95D) {
            ux = 1.0D; uy = 0.0D; uz = 0.0D;
        }
        double sx = dy * uz - dz * uy;
        double sy = dz * ux - dx * uz;
        double sz = dx * uy - dy * ux;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1.0E-6D) return;
        sx /= sl; sy /= sl; sz /= sl;
        double tx = sy * dz - sz * dy;
        double ty = sz * dx - sx * dz;
        double tz = sx * dy - sy * dx;

        float[][] ring = new float[8][3];
        for (int i = 0; i < 4; i++) {
            double ca = Math.cos(Math.PI * 0.5D * i);
            double sa = Math.sin(Math.PI * 0.5D * i);
            double ox = sx * ca + tx * sa;
            double oy = sy * ca + ty * sa;
            double oz = sz * ca + tz * sa;
            ring[i] = new float[]{(float) (a[0] + ox * r), (float) (a[1] + oy * r), (float) (a[2] + oz * r)};
            ring[i + 4] = new float[]{(float) (b[0] + ox * r), (float) (b[1] + oy * r), (float) (b[2] + oz * r)};
        }
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            int shade = (i % 2 == 0) ? c : Math.max(40, (int) (c * 0.72F));
            pipeQuad(buf, ring[i], ring[i + 4], ring[j + 4], ring[j], lightU, lightV, shade);
        }
    }

    private static void pipeQuad(BufferBuilder buf, float[] a, float[] b, float[] c, float[] d,
                                 int lightU, int lightV, int col) {
        float u0 = pipe.getMinU(), u1 = pipe.getMaxU();
        float v0 = pipe.getMinV(), v1 = pipe.getMaxV();
        buf.pos(a[0], a[1], a[2]).tex(u0, v1).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(b[0], b[1], b[2]).tex(u0, v0).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(c[0], c[1], c[2]).tex(u1, v0).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
        buf.pos(d[0], d[1], d[2]).tex(u1, v1).lightmap(lightU, lightV).color(col, col, col, 255).endVertex();
    }

    private static long hashCell(int a, int b) {
        long h = ((long) a << 32) ^ (b & 0xFFFFFFFFL);
        h += 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static long cellKey(int hx, int hz) {
        return ((long) hx << 32) ^ (hz & 0xFFFFFFFFL);
    }

    /**
     * 采样一块盖板周围的亮度：中心（权重最高）+ 四邻 + 四角，做轻度平滑，
     * 让靠近火光/灯光/阴影的盖板自然亮一点或暗一点；叠加一个确定性的小块内噪声，
     * 即使整片都是同样的天空亮度也不会像一整块纯色。
     */
    private static float sampleCellLight(World world, double wx, double wy, double wz, long seed) {
        if (world == null) return 0.8F;
        int bx = (int) Math.floor(wx);
        int by = (int) Math.floor(wy);
        int bz = (int) Math.floor(wz);
        int[][] offs = {
                {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        float[] weights = {0.36F, 0.09F, 0.09F, 0.09F, 0.09F, 0.04F, 0.04F, 0.04F, 0.04F};
        float acc = 0.0F;
        float wsum = 0.0F;
        for (int i = 0; i < offs.length; i++) {
            BlockPos p = new BlockPos(bx + offs[i][0], by, bz + offs[i][1]);
            if (!world.isBlockLoaded(p)) continue;
            float l = world.getLightBrightness(p);
            acc += l * weights[i];
            wsum += weights[i];
        }
        float avg = wsum > 0.0F ? acc / wsum : 0.6F;
        // 确定性 hash：同一块位置每次渲染都一样，但每块之间有轻微差别
        long h = seed + 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        float n = (h & 0xFFFFFFL) / 16777215.0F;
        float variation = 0.92F + 0.14F * n; // 0.92 .. 1.06
        return Math.max(0.12F, Math.min(1.0F, avg * variation));
    }

    /**
     * 在顶盖整体形状的外围画一圈深色边框 + 内侧浅色倒角线。
     * cells 使用半格坐标（乘 2 的整数），每格盖板占 [hx*0.5, hx*0.5+1]。
     */
    private static void drawOutlineLocal(java.util.Set<Long> cells, float topY, float light) {
        drawOutlineLocal(cells, topY, light, null);
    }

    private static void drawOutlineLocal(java.util.Set<Long> cells, float topY, float light,
                                         java.util.Map<Long, Float> lifts) {
        if (cells.isEmpty()) return;
        float br = Math.max(0.35F, Math.min(1.0F, light));
        int dr = (int) (42 * br), dg = (int) (46 * br), db = (int) (53 * br);
        int lr = (int) (205 * br), lg = (int) (212 * br), lb = (int) (220 * br);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableTexture2D();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (Long keyObj : cells) {
                long key = keyObj.longValue();
                int hx = (int) (key >> 32);
                int hz = (int) key;
                float x0 = hx * 0.5F;
                float z0 = hz * 0.5F;
                float x1 = x0 + 1.0F;
                float z1 = z0 + 1.0F;
                float edgeY = topY + (lifts != null ? lifts.getOrDefault(keyObj, 0.0F) : 0.0F);
                // -x 边，内法线 +x
                if (!cells.contains(cellKey(hx - 2, hz))) {
                    outlineEdge(buf, x0, z0, x0, z1, 1, 0, edgeY, dr, dg, db, lr, lg, lb);
                }
                // +x 边，内法线 -x
                if (!cells.contains(cellKey(hx + 2, hz))) {
                    outlineEdge(buf, x1, z1, x1, z0, -1, 0, edgeY, dr, dg, db, lr, lg, lb);
                }
                // -z 边，内法线 +z
                if (!cells.contains(cellKey(hx, hz - 2))) {
                    outlineEdge(buf, x1, z0, x0, z0, 0, 1, edgeY, dr, dg, db, lr, lg, lb);
                }
                // +z 边，内法线 -z
                if (!cells.contains(cellKey(hx, hz + 2))) {
                    outlineEdge(buf, x0, z1, x1, z1, 0, -1, edgeY, dr, dg, db, lr, lg, lb);
                }
            }
            tess.draw();

            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableTexture2D();
            GlStateManager.enableLighting();
        } finally {
            GlStateManager.popMatrix();
        }
    }

    private static void outlineEdge(BufferBuilder buf,
                                    float ax, float az, float bx, float bz,
                                    float nx, float nz, float y,
                                    int dr, int dg, int db,
                                    int lr, int lg, int lb) {
        // 深色外边条：从边界外 0.03 到内侧 0.12
        stripColor(buf, ax, az, bx, bz, nx, nz, y, -0.03F, 0.12F, dr, dg, db, 255);
        // 浅色内倒角线：从内侧 0.115 到 0.155
        stripColor(buf, ax, az, bx, bz, nx, nz, y + 0.0008F, 0.115F, 0.155F, lr, lg, lb, 235);
    }

    private static void stripColor(BufferBuilder buf,
                                   float ax, float az, float bx, float bz,
                                   float nx, float nz, float y,
                                   float inset0, float inset1,
                                   int r, int g, int b, int a) {
        float p0x = ax + nx * inset0, p0z = az + nz * inset0;
        float p1x = bx + nx * inset0, p1z = bz + nz * inset0;
        float p2x = bx + nx * inset1, p2z = bz + nz * inset1;
        float p3x = ax + nx * inset1, p3z = az + nz * inset1;
        buf.pos(p0x, y, p0z).color(r, g, b, a).endVertex();
        buf.pos(p1x, y, p1z).color(r, g, b, a).endVertex();
        buf.pos(p2x, y, p2z).color(r, g, b, a).endVertex();
        buf.pos(p3x, y, p3z).color(r, g, b, a).endVertex();
    }

    private static void quadFlyingFmt(BufferBuilder buf, TextureAtlasSprite s,
                                      float ax, float ay, float az,
                                      float bx, float by, float bz,
                                      float cx, float cy, float cz,
                                      float dx, float dy, float dz,
                                      int lightU, int lightV, int c) {
        float u0 = s.getMinU(), u1 = s.getMaxU();
        float v0 = s.getMinV(), v1 = s.getMaxV();
        buf.pos(ax, ay, az).tex(u0, v1).lightmap(lightU, lightV).color(c, c, c, 255).endVertex();
        buf.pos(bx, by, bz).tex(u0, v0).lightmap(lightU, lightV).color(c, c, c, 255).endVertex();
        buf.pos(cx, cy, cz).tex(u1, v0).lightmap(lightU, lightV).color(c, c, c, 255).endVertex();
        buf.pos(dx, dy, dz).tex(u1, v1).lightmap(lightU, lightV).color(c, c, c, 255).endVertex();
    }

    /**
     * 按“整块或某个 1/4 通道区域跳起”绘制盖板。
     * jump<=0 或 part<0 时画完整整块；否则固定画其余 3 个区域，把选中的 1/4 区域向上平移 jump 格。
     * 选中区域顶/底面取整张顶盖贴图对应的 1/4，侧面取整张侧面贴图的左/右一半，纹路与原位置对齐。
     */
    public static void drawLidAt(float light, double jump, int part) {
        if (jump <= 1.0E-4D || part < 0 || part > 3) {
            drawPlateAt(light);
            return;
        }
        initSprites();
        if (top == null) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(ATLAS);

        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.color(light, light, light, 1.0F);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        float[] ex = {-0.003F, 0.5F, 1.003F};
        float[] ez = {-0.003F, 0.5F, 1.003F};
        for (int qi = 0; qi < 4; qi++) {
            int qx = qi & 1;
            int qz = (qi >> 1) & 1;
            double dy = qi == part ? jump : 0.0D;
            drawLidQuadrant(buf, ex[qx], ex[qx + 1], ez[qz], ez[qz + 1],
                    (float) (-0.003D + dy), (float) (1.003D + dy), qx, qz);
        }
        tess.draw();

        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    private static void drawLidQuadrant(BufferBuilder buf, float x0, float x1, float z0, float z1,
                                        float y0, float y1, int qx, int qz) {
        // 贴图坐标按标准 0..16 划分成 2×2，不用带 0.003 外扩的几何坐标，避免采样到图集相邻像素
        float uL = qx * 8.0F, uR = (qx + 1) * 8.0F;
        float vTop = qz * 8.0F, vBot = (qz + 1) * 8.0F;
        // 底面（朝下）：u 随 z，v 随 1-x
        float bu0 = qz * 8.0F, bu1 = (qz + 1) * 8.0F;
        float bvNearX0 = (2 - qx) * 8.0F, bvNearX1 = (1 - qx) * 8.0F;
        texQuad(buf, bottom,
                x0, y0, z0, bu0, bvNearX0,
                x1, y0, z0, bu0, bvNearX1,
                x1, y0, z1, bu1, bvNearX1,
                x0, y0, z1, bu1, bvNearX0);
        // 顶面（朝上）：u 随 x，v 随 1-z
        float tu0 = uL, tu1 = uR;
        float tvNearZ0 = (2 - qz) * 8.0F, tvNearZ1 = (1 - qz) * 8.0F;
        texQuad(buf, top,
                x0, y1, z0, tu0, tvNearZ0,
                x0, y1, z1, tu0, tvNearZ1,
                x1, y1, z1, tu1, tvNearZ1,
                x1, y1, z0, tu1, tvNearZ0);
        // 北面 -z：u 随 x，取侧面贴图对应的一半
        texQuad(buf, side,
                x0, y0, z0, uL, 16.0F,
                x0, y1, z0, uL, 0.0F,
                x1, y1, z0, uR, 0.0F,
                x1, y0, z0, uR, 16.0F);
        // 南面 +z：从 +z 看 x 反向，取侧面贴图对应的另一半
        float suNearX1 = (1 - qx) * 8.0F, suNearX0 = (2 - qx) * 8.0F;
        texQuad(buf, side,
                x1, y0, z1, suNearX1, 16.0F,
                x1, y1, z1, suNearX1, 0.0F,
                x0, y1, z1, suNearX0, 0.0F,
                x0, y0, z1, suNearX0, 16.0F);
        // 西面 -x：u 随 1-z
        float wuNearZ1 = (1 - qz) * 8.0F, wuNearZ0 = (2 - qz) * 8.0F;
        texQuad(buf, side,
                x0, y0, z1, wuNearZ1, 16.0F,
                x0, y1, z1, wuNearZ1, 0.0F,
                x0, y1, z0, wuNearZ0, 0.0F,
                x0, y0, z0, wuNearZ0, 16.0F);
        // 东面 +x：u 随 z
        float eu0 = qz * 8.0F, eu1 = (qz + 1) * 8.0F;
        texQuad(buf, side,
                x1, y0, z0, eu0, 16.0F,
                x1, y1, z0, eu0, 0.0F,
                x1, y1, z1, eu1, 0.0F,
                x1, y0, z1, eu1, 16.0F);
    }

    private static void texQuad(BufferBuilder buf, TextureAtlasSprite s,
                                float ax, float ay, float az, float au, float av,
                                float bx, float by, float bz, float bu, float bv,
                                float cx, float cy, float cz, float cu, float cv,
                                float dx, float dy, float dz, float du, float dv) {
        buf.pos(ax, ay, az).tex(s.getInterpolatedU(au), s.getInterpolatedV(av)).endVertex();
        buf.pos(bx, by, bz).tex(s.getInterpolatedU(bu), s.getInterpolatedV(bv)).endVertex();
        buf.pos(cx, cy, cz).tex(s.getInterpolatedU(cu), s.getInterpolatedV(cv)).endVertex();
        buf.pos(dx, dy, dz).tex(s.getInterpolatedU(du), s.getInterpolatedV(dv)).endVertex();
    }

    /**
     * 在世界坐标处画一块盖板（1x1，厚 0.25），调用前请先自己 translate 到目标位置。
     * 贴图带透明通道，这里统一开 alpha test + blend。
     */
    public static void drawPlateAt(float light) {
        initSprites();
        if (top == null) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(ATLAS);

        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.color(light, light, light, 1.0F);

        // 整个方块（比格子略大 0.003 格，把 HBM 自带的 0.25 厚原版盖板模型完全盖住，避免 z-fighting）
        drawBox(-0.003F, -0.003F, -0.003F, 1.003F, 1.003F, 1.003F);

        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /**
     * 飞行顶盖实体专用：实体渲染阶段 GL 状态和世界最后渲染阶段不同（贴图可能没开/颜色状态不对），
     * 这里显式开启贴图、强制绑定方块图集，并用带顶点颜色和光照图的格式画同一个整块立方体，
     * 避免飞在天上变成纯白无贴图方块。平时柱顶的静态顶盖绘制（drawPlateAt）不受影响。
     */
    public static void drawPlateFlying() {
        initSprites();
        if (top == null) return;

        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        Minecraft.getMinecraft().getTextureManager().bindTexture(ATLAS);

        drawBoxFlying(-0.003F, -0.003F, -0.003F, 1.003F, 1.003F, 1.003F);

        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    private static void drawBoxFlying(float x0, float y0, float z0, float x1, float y1, float z1) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        quadFlying(buf, bottom, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quadFlying(buf, top, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quadFlying(buf, side, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quadFlying(buf, side, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
        quadFlying(buf, side, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
        quadFlying(buf, side, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        tess.draw();
    }

    private static void quadFlying(BufferBuilder buf, TextureAtlasSprite s,
                                   float ax, float ay, float az, float bx, float by, float bz,
                                   float cx, float cy, float cz, float dx, float dy, float dz) {
        buf.pos(ax, ay, az).tex(s.getMinU(), s.getMaxV()).lightmap(240, 240).color(255, 255, 255, 255).endVertex();
        buf.pos(bx, by, bz).tex(s.getMinU(), s.getMinV()).lightmap(240, 240).color(255, 255, 255, 255).endVertex();
        buf.pos(cx, cy, cz).tex(s.getMaxU(), s.getMinV()).lightmap(240, 240).color(255, 255, 255, 255).endVertex();
        buf.pos(dx, dy, dz).tex(s.getMaxU(), s.getMaxV()).lightmap(240, 240).color(255, 255, 255, 255).endVertex();
    }

    private static void drawBox(float x0, float y0, float z0, float x1, float y1, float z1) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        quad(buf, bottom, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(buf, top, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(buf, side, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(buf, side, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
        quad(buf, side, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
        quad(buf, side, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        tess.draw();
    }

    private static void quad(BufferBuilder buf, TextureAtlasSprite s,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        buf.pos(ax, ay, az).tex(s.getMinU(), s.getMaxV()).endVertex();
        buf.pos(bx, by, bz).tex(s.getMinU(), s.getMinV()).endVertex();
        buf.pos(cx, cy, cz).tex(s.getMaxU(), s.getMinV()).endVertex();
        buf.pos(dx, dy, dz).tex(s.getMaxU(), s.getMaxV()).endVertex();
    }
}
