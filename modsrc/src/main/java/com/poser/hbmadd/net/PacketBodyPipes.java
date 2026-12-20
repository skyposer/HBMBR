package com.poser.hbmadd.net;

import com.poser.hbmadd.client.BodyPipeFx;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 蒸汽爆炸时从反应堆主体底部向上抽出的通道管：把这次爆炸涉及的所有柱芯坐标
 * （x, y, z 三元组，y 是柱芯底部方块坐标）和柱体高度发给客户端，由 BodyPipeFx 绘制。
 * elapsed 是距离爆炸已经过去的 tick 数：新玩家中途进来时管道直接按长好的状态显示。
 */
public class PacketBodyPipes implements IMessage {

    public int height;
    public int elapsed;
    public int[] cores;

    public PacketBodyPipes() {
    }

    public PacketBodyPipes(int height, int[] cores, int elapsed) {
        this.height = height;
        this.cores = cores;
        this.elapsed = elapsed;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        height = buf.readInt();
        elapsed = buf.readInt();
        int count = buf.readUnsignedShort();
        cores = new int[count * 3];
        for (int i = 0; i < cores.length; i++) {
            cores[i] = buf.readInt();
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(height);
        buf.writeInt(elapsed);
        int count = cores == null ? 0 : cores.length / 3;
        buf.writeShort(count);
        for (int i = 0; i < count * 3; i++) {
            buf.writeInt(cores[i]);
        }
    }

    public static class Handler implements IMessageHandler<PacketBodyPipes, IMessage> {
        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketBodyPipes msg, MessageContext ctx) {
            if (msg.cores != null && msg.cores.length >= 3) {
                BodyPipeFx.add(msg.height, msg.cores, msg.elapsed);
            }
            return null;
        }
    }
}