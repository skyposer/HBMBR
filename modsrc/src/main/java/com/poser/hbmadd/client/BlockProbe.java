package com.poser.hbmadd.client;

import com.poser.hbmadd.HbmAdd;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.block.model.ModelManager;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import java.util.List;

/** 射线打方块，把这个面用到的贴图（sprite 名）打印到聊天栏。 */
public class BlockProbe {

    public static void probe(EntityPlayer player) {
        RayTraceResult hit = Minecraft.getMinecraft().objectMouseOver;
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) {
            msg(player, TextFormatting.RED + "没有对准方块");
            return;
        }

        BlockPos pos = hit.getBlockPos();
        IBlockState state = Minecraft.getMinecraft().world.getBlockState(pos);
        String id = state.getBlock().getRegistryName() == null
                ? state.getBlock().getClass().getName()
                : state.getBlock().getRegistryName().toString();
        int meta = state.getBlock().getMetaFromState(state);

        msg(player, TextFormatting.AQUA + "方块: " + id + "  meta=" + meta + "  pos=" + pos);
        msg(player, TextFormatting.AQUA + "命中的面: " + hit.sideHit + "  坐标: "
                + String.format("%.2f, %.2f, %.2f", hit.hitVec.x, hit.hitVec.y, hit.hitVec.z));

        try {
            ModelManager mm = Minecraft.getMinecraft().getRenderItem().getItemModelMesher().getModelManager();
            IBakedModel model = mm.getBlockModelShapes().getModelForState(state);
            if (model != null) {
                List<BakedQuad> quads = model.getQuads(state, hit.sideHit, 0);
                if (quads.isEmpty()) quads = model.getQuads(state, null, 0);
                if (quads.isEmpty()) {
                    msg(player, TextFormatting.GRAY + "这个面没有独立 quad（可能是动态模型）");
                }
                int i = 0;
                for (BakedQuad q : quads) {
                    if (i++ > 8) break;
                    TextureAtlasSprite s = q.getSprite();
                    msg(player, TextFormatting.GREEN + "  quad[" + (i - 1) + "] sprite="
                            + (s == null ? "null" : s.getIconName())
                            + "  方向=" + q.getFace());
                }
            }
        } catch (Throwable t) {
            msg(player, TextFormatting.RED + "读取模型失败: " + t);
            if (HbmAdd.LOG != null) HbmAdd.LOG.warn("probe failed", t);
        }

        msg(player, TextFormatting.YELLOW + "覆盖层当前: " + TuneState.describe());
        msg(player, TextFormatting.GRAY + "调参: /hbmadd off <x> <y> <z>   /hbmadd uv <u> <v>   /hbmadd uvscale <s>   /hbmadd reset");
    }

    public static void msg(EntityPlayer player, String text) {
        if (player != null) player.sendMessage(new TextComponentString(text));
    }
}
