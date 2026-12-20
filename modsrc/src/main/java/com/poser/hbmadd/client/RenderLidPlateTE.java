package com.poser.hbmadd.client;

import com.poser.hbmadd.tile.TileEntityLidPlate;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.util.math.BlockPos;

/**
 * 每块盖板的 BER：位置 = 自身方块位置 + (顶盖主体当前位置 - 主体基准)。
 * 主体一动，所有盖板跟着动，天然是一个整体。
 */
public class RenderLidPlateTE extends TileEntitySpecialRenderer<TileEntityLidPlate> {

    @Override
    public void render(TileEntityLidPlate te, double x, double y, double z, float partialTicks,
                       int destroyStage, float alpha) {
        if (te == null || te.getWorld() == null) return;
        BlockPos pos = te.getPos();
        net.minecraft.block.state.IBlockState st = te.getWorld().getBlockState(pos);
        if (!(st.getBlock() instanceof com.poser.hbmadd.block.BlockLidPlate)) return;
        if (!st.getValue(com.poser.hbmadd.block.BlockLidPlate.SHOW)) return;

        double jump = 0.0D;
        Double j = CoverRenderer.JUMPS.get(pos);
        if (j != null) jump = j;
        Integer pp = CoverRenderer.PARTS.get(pos);
        int part = pp == null ? -1 : pp.intValue();

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x + CapMasterState.dx(), y + CapMasterState.dy(),
                    z + CapMasterState.dz());
            float light = Math.max(0.42F, te.getWorld().getLightBrightness(pos.up(1)));
            CoverRenderer.drawLidAt(light, jump, part);
        } finally {
            GlStateManager.popMatrix();
        }
    }
}
