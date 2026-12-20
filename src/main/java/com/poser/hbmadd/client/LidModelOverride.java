package com.poser.hbmadd.client;

import com.hbm.blocks.machine.rbmk.RBMKBase;
import com.poser.hbmadd.HbmAdd;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.vecmath.Matrix4f;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 直接换掉 HBM 原版的 RBMK 顶盖烘焙模型。
 *
 * <p>HBM 给每个 RBMK 方块烤了一个 {@code RBMKColumnBakedModel}，状态带盖（meta 13/15）时
 * 会在柱子局部 y=4 处追加一块 0.25 厚的原版盖板。这里在 ModelBakeEvent 的最后一步
 * 把对应 {@code #normal} 烘焙模型包一层：</p>
 * <ul>
 *   <li>无敌版的柱子本体四边形照原样返回；</li>
 *   <li>原版盖子使用的 4 张盖子贴图只读四边形全部剔除（原版顶盖模型永远不画）；</li>
 *   <li>换成我们自己的整块方块立方体（读取 {@code hbmadd:rbmk_lid_plate} 的方块模型，
 *       整体上移 4 格，正好落在柱芯上方 core+4 那一整格）。</li>
 * </ul>
 * 这样所有带盖的 RBMK 柱子（燃料棒/控制棒/锅炉等）不用放任何额外方块，
 * 自动显示自定义整块顶盖；也不碰方块状态和方块实体，燃料不可能再被刷没。
 */
@SideOnly(Side.CLIENT)
public class LidModelOverride {

    /** 顶盖整块方块相对柱芯局部坐标的 Y 偏移（原版盖板就画在局部 y=4 附近） */
    private static final float LID_Y_OFFSET = 4.0F;

    private static Map<EnumFacing, List<BakedQuad>> ourQuads = Collections.emptyMap();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onModelBake(ModelBakeEvent event) {
        try {
            bake(event);
        } catch (Throwable t) {
            if (HbmAdd.LOG != null) HbmAdd.LOG.error("hbmadd lid model override failed", t);
        }
    }

    private void bake(ModelBakeEvent event) {
        // 1. 找到我们自己的整块盖板烘焙模型（方块状态 show=false 对应的那一份）
        IBakedModel plateModel = null;
        for (net.minecraft.client.renderer.block.model.ModelResourceLocation key : event.getModelRegistry().getKeys()) {
            if (!"hbmadd".equals(key.getResourceDomain())) continue;
            if (!"rbmk_lid_plate".equals(key.getResourcePath())) continue;
            String variant = key.getVariant();
            if ("show=false".equals(variant)) {
                plateModel = event.getModelRegistry().getObject(key);
                break;
            }
            if (plateModel == null && !"inventory".equals(variant)) {
                plateModel = event.getModelRegistry().getObject(key);
            }
        }
        if (plateModel == null) plateModel = event.getModelRegistry().getObject(
                new net.minecraft.client.renderer.block.model.ModelResourceLocation("hbmadd", "rbmk_lid_plate#inventory"));
        if (plateModel == null) {
            if (HbmAdd.LOG != null) HbmAdd.LOG.warn("hbmadd lid model not found, skip RBMK lid override");
            return;
        }

        // 2. 把整块盖板方块模型的四边形整体上移 4 格，按朝向分组缓存
        Map<EnumFacing, List<BakedQuad>> shifted = new EnumMap<>(EnumFacing.class);
        for (EnumFacing f : EnumFacing.values()) {
            List<BakedQuad> src = plateModel.getQuads(null, f, 0L);
            if (src == null || src.isEmpty()) {
                shifted.put(f, Collections.emptyList());
                continue;
            }
            List<BakedQuad> dst = new ArrayList<>(src.size());
            for (BakedQuad q : src) {
                BakedQuad sq = shiftY(q, LID_Y_OFFSET);
                if (sq != null) dst.add(sq);
            }
            shifted.put(f, dst);
        }
        List<BakedQuad> general = plateModel.getQuads(null, null, 0L);
        if (general != null && !general.isEmpty()) {
            // 一般四边形没有朝向，直接塞给每个面（正常立方体模型不会走到这里）
            for (EnumFacing f : EnumFacing.values()) {
                List<BakedQuad> list = new ArrayList<>(shifted.get(f));
                for (BakedQuad q : general) {
                    BakedQuad sq = shiftY(q, LID_Y_OFFSET);
                    if (sq != null) list.add(sq);
                }
                shifted.put(f, list);
            }
        }
        ourQuads = shifted;

        // 3. 遍历注册表里所有 RBMK 方块的烘焙模型，只换世界渲染用的那份（inventory 保留原样）
        int replaced = 0;
        for (net.minecraft.client.renderer.block.model.ModelResourceLocation key
                : new ArrayList<>(event.getModelRegistry().getKeys())) {
            String variant = key.getVariant();
            if ("inventory".equals(variant)) continue;
            IBakedModel old = event.getModelRegistry().getObject(key);
            if (old == null || old instanceof LidModelOverride.WrappedModel) continue;
            if (!old.getClass().getName().equals("com.hbm.render.model.RBMKColumnBakedModel")) continue;

            // 只有确实是 RBMKBase 方块的模型才包
            net.minecraft.block.Block block = net.minecraftforge.fml.common.registry.ForgeRegistries.BLOCKS.getValue(
                    new net.minecraft.util.ResourceLocation(key.getResourceDomain(), key.getResourcePath()));
            if (!(block instanceof RBMKBase)) continue;

            event.getModelRegistry().putObject(key, new WrappedModel(old, key));
            replaced++;
        }
        if (HbmAdd.LOG != null) HbmAdd.LOG.info("hbmadd replaced {} RBMK baked models with full-block lids", replaced);
    }

    /** 复制一个 BakedQuad 并把所有顶点的 Y 坐标加上 dy */
    private static BakedQuad shiftY(BakedQuad quad, float dy) {
        try {
            int[] src = quad.getVertexData();
            VertexFormat fmt = quad.getFormat();
            int stride = fmt == null ? 8 : fmt.getIntegerSize();
            if (stride <= 0) stride = 8;
            int[] dst = new int[src.length];
            System.arraycopy(src, 0, dst, 0, src.length);
            for (int v = 0; v < 4; v++) {
                int base = v * stride;
                if (base + 1 >= dst.length) break;
                float y = Float.intBitsToFloat(dst[base + 1]);
                dst[base + 1] = Float.floatToIntBits(y + dy);
            }
            return new BakedQuad(dst, quad.getTintIndex(), quad.getFace(), quad.getSprite(),
                    quad.shouldApplyDiffuseLighting(), fmt);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 包装原版 RBMK 烘焙模型：带盖状态剔除原版盖板四边形并追加我们的整块立方体 */
    @SideOnly(Side.CLIENT)
    private static class WrappedModel implements IBakedModel {

        private final IBakedModel delegate;
        private final TextureAtlasSprite[] lidSprites;
        private final TextureAtlasSprite[] bodySprites;
        private final boolean haveLidSprites;

        WrappedModel(IBakedModel delegate, net.minecraft.client.renderer.block.model.ModelResourceLocation key) {
            this.delegate = delegate;
            net.minecraft.block.Block block = net.minecraftforge.fml.common.registry.ForgeRegistries.BLOCKS.getValue(
                    new net.minecraft.util.ResourceLocation(key.getResourceDomain(), key.getResourcePath()));
            TextureAtlasSprite top = fieldSprite(block, "topSprite");
            TextureAtlasSprite side = fieldSprite(block, "sideSprite");
            TextureAtlasSprite coverTop = fieldSprite(block, "coverTopSprite");
            TextureAtlasSprite coverSide = fieldSprite(block, "coverSideSprite");
            TextureAtlasSprite glassTop = fieldSprite(block, "glassTopSprite");
            TextureAtlasSprite glassSide = fieldSprite(block, "glassSideSprite");
            this.bodySprites = new TextureAtlasSprite[]{top, side};
            List<TextureAtlasSprite> lids = new ArrayList<>(4);
            addSprite(lids, coverTop);
            addSprite(lids, coverSide);
            addSprite(lids, glassTop);
            addSprite(lids, glassSide);
            this.lidSprites = lids.toArray(new TextureAtlasSprite[0]);
            this.haveLidSprites = this.lidSprites.length > 0;
        }

        private static void addSprite(List<TextureAtlasSprite> list, TextureAtlasSprite s) {
            if (s != null && !list.contains(s)) list.add(s);
        }

        private static TextureAtlasSprite fieldSprite(net.minecraft.block.Block block, String name) {
            if (block == null) return null;
            Class<?> c = block.getClass();
            while (c != null && c != Object.class) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    Object v = f.get(block);
                    if (v instanceof TextureAtlasSprite) return (TextureAtlasSprite) v;
                } catch (Throwable ignored) {
                    // 继续往父类找
                }
                c = c.getSuperclass();
            }
            return null;
        }

        private boolean isLidQuad(BakedQuad q) {
            if (q == null) return false;
            TextureAtlasSprite sp = q.getSprite();
            if (sp == null) return false;
            if (haveLidSprites) {
                for (TextureAtlasSprite lid : lidSprites) {
                    if (lid == sp) return true;
                }
                // 贴图对象对不上时再按贴图名兜底
                String n = sp.getIconName();
                if (n != null && (n.contains("lid") || n.contains("cover") || n.contains("glass"))) {
                    for (TextureAtlasSprite bs : bodySprites) {
                        if (bs == sp) return false;
                    }
                    return true;
                }
                return false;
            }
            // 拿不到原版盖子贴图时：只保留柱子本体的顶/侧贴图四边形
            if (bodySprites[0] == null && bodySprites[1] == null) return false;
            for (TextureAtlasSprite bs : bodySprites) {
                if (bs != null && bs == sp) return false;
            }
            return true;
        }

        @Override
        public List<BakedQuad> getQuads(IBlockState state, EnumFacing side, long rand) {
            List<BakedQuad> base = delegate.getQuads(state, side, rand);
            if (state == null || side == null) return base;
            net.minecraft.block.Block block = state.getBlock();
            if (!(block instanceof RBMKBase)) return base;
            int lidType = RBMKBase.metaToLid(block.getMetaFromState(state));
            if (lidType <= 0) return base;
            List<BakedQuad> extra = ourQuads.get(side);
            if (extra == null || extra.isEmpty()) return base;
            List<BakedQuad> out = new ArrayList<>(base.size() + extra.size());
            for (BakedQuad q : base) {
                if (!isLidQuad(q)) out.add(q);
            }
            out.addAll(extra);
            return out;
        }

        @Override
        public boolean isAmbientOcclusion() {
            return delegate.isAmbientOcclusion();
        }

        @Override
        public boolean isGui3d() {
            return delegate.isGui3d();
        }

        @Override
        public boolean isBuiltInRenderer() {
            return delegate.isBuiltInRenderer();
        }

        @Override
        public TextureAtlasSprite getParticleTexture() {
            return delegate.getParticleTexture();
        }

        @Override
        public ItemCameraTransforms getItemCameraTransforms() {
            return delegate.getItemCameraTransforms();
        }

        @Override
        public ItemOverrideList getOverrides() {
            return delegate.getOverrides();
        }

        @Override
        public org.apache.commons.lang3.tuple.Pair<? extends IBakedModel, Matrix4f> handlePerspective(
                ItemCameraTransforms.TransformType cameraTransformType) {
            return delegate.handlePerspective(cameraTransformType);
        }
    }
}