package com.poser.hbmadd.client;

import com.poser.hbmadd.entity.EntityRBMKCap;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;

/**
 * 飞行顶盖实体本身不再在实体渲染阶段绘制。
 * 顶盖统一由 CoverRenderer 在 RenderWorldLast 阶段用和静态顶盖相同的贴图绘制路径画，
 * 避免实体渲染阶段 GL 状态下发丢贴图变成白块。
 */
public class RenderRBMKCap extends Render<EntityRBMKCap> {

    public RenderRBMKCap(RenderManager renderManager) {
        super(renderManager);
    }

    @Override
    public void doRender(EntityRBMKCap entity, double x, double y, double z, float entityYaw, float partialTicks) {
        // 绘制在 CoverRenderer.onRenderWorldLast 里统一完成
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityRBMKCap entity) {
        return TextureMap.LOCATION_BLOCKS_TEXTURE;
    }
}
