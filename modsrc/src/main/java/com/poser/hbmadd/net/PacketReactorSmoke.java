package com.poser.hbmadd.net;

import com.poser.hbmadd.client.RbmkSmokeFx;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** 爆炸后堆芯顶部持续冒黑烟：通知客户端在指定位置挂一个 Cursed Addon 风格黑烟发射器 */
public class PacketReactorSmoke implements IMessage {

    public double x, y, z;
    public float scale;

    public PacketReactorSmoke() {
    }

    public PacketReactorSmoke(double x, double y, double z, float scale) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.scale = scale;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        x = buf.readDouble();
        y = buf.readDouble();
        z = buf.readDouble();
        scale = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(scale);
    }

    public static class Handler implements IMessageHandler<PacketReactorSmoke, IMessage> {
        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketReactorSmoke msg, MessageContext ctx) {
            RbmkSmokeFx.add(msg.x, msg.y, msg.z, msg.scale);
            return null;
        }
    }
}
