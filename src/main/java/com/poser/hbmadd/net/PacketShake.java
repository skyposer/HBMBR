package com.poser.hbmadd.net;

import com.poser.hbmadd.client.ClientShake;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class PacketShake implements IMessage {

    public double x, y, z;
    public float intensity, range;
    public int duration;
    public boolean ring;

    public PacketShake() {
    }

    public PacketShake(double x, double y, double z, float intensity, float range, int duration, boolean ring) {
        this.x = x; this.y = y; this.z = z;
        this.intensity = intensity; this.range = range;
        this.duration = duration; this.ring = ring;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        x = buf.readDouble(); y = buf.readDouble(); z = buf.readDouble();
        intensity = buf.readFloat(); range = buf.readFloat();
        duration = buf.readInt(); ring = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeDouble(x); buf.writeDouble(y); buf.writeDouble(z);
        buf.writeFloat(intensity); buf.writeFloat(range);
        buf.writeInt(duration); buf.writeBoolean(ring);
    }

    public static class Handler implements IMessageHandler<PacketShake, IMessage> {
        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketShake msg, MessageContext ctx) {
            ClientShake.onShake(msg.x, msg.y, msg.z, msg.intensity, msg.range, msg.duration, msg.ring);
            return null;
        }
    }
}
