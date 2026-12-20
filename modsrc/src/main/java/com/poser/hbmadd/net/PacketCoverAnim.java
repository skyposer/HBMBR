package com.poser.hbmadd.net;

import com.poser.hbmadd.client.CoverRenderer;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class PacketCoverAnim implements IMessage {

    public BlockPos pos;
    /** 渲染层把顶盖模型抬高的高度（格） */
    public double jump;
    /** 碰撞体积跟着上下移动的高度（格）：自己动画时等于 jump，朋友的 Cursed Edition 动画时是它的 leafia$jumpHeight */
    public double lift;
    /** 跳起的是顶盖 4 个通道区域中的哪一个（0..3，-1 = 整块/未指定） */
    public int part = -1;

    public PacketCoverAnim() {
    }

    public PacketCoverAnim(BlockPos pos, double jump) {
        this(pos, jump, 0.0D);
    }

    public PacketCoverAnim(BlockPos pos, double jump, double lift) {
        this.pos = pos;
        this.jump = jump;
        this.lift = lift;
    }

    public PacketCoverAnim(BlockPos pos, double jump, double lift, int part) {
        this.pos = pos;
        this.jump = jump;
        this.lift = lift;
        this.part = part;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
        jump = buf.readDouble();
        lift = buf.readDouble();
        part = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(pos.getX());
        buf.writeInt(pos.getY());
        buf.writeInt(pos.getZ());
        buf.writeDouble(jump);
        buf.writeDouble(lift);
        buf.writeInt(part);
    }

    public static class Handler implements IMessageHandler<PacketCoverAnim, IMessage> {

        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketCoverAnim msg, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                if (Double.isNaN(msg.jump)) {
                    CoverRenderer.JUMPS.remove(msg.pos);
                    CoverRenderer.PARTS.remove(msg.pos);
                    CoverRenderer.REMOVED.add(msg.pos);
                    com.poser.hbmadd.rbmk.LidJump.clear(msg.pos);
                } else {
                    CoverRenderer.REMOVED.remove(msg.pos);
                    CoverRenderer.JUMPS.put(msg.pos, msg.jump);
                    if (msg.part >= 0) CoverRenderer.PARTS.put(msg.pos, msg.part);
                    else CoverRenderer.PARTS.remove(msg.pos);
                    com.poser.hbmadd.rbmk.LidJump.set(msg.pos, msg.lift);
                }
            });
            return null;
        }
    }
}