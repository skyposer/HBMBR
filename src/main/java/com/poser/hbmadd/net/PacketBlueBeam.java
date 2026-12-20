package com.poser.hbmadd.net;

import com.poser.hbmadd.client.BlueBeamFx;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** 爆炸后堆芯上方的蓝色电离空气辐射光柱（默认持续 5 分钟） */
public class PacketBlueBeam implements IMessage {

    public double x, y, z;
    public int duration;

    public PacketBlueBeam() {
    }

    public PacketBlueBeam(double x, double y, double z, int duration) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.duration = duration;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        x = buf.readDouble();
        y = buf.readDouble();
        z = buf.readDouble();
        duration = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeInt(duration);
    }

    public static class Handler implements IMessageHandler<PacketBlueBeam, IMessage> {
        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketBlueBeam msg, MessageContext ctx) {
            BlueBeamFx.add(msg.x, msg.y, msg.z, msg.duration);
            return null;
        }
    }
}
