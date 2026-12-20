package com.poser.hbmadd.net;

import com.poser.hbmadd.client.ClientEffects;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Server -> client: spawn a cluster of steam jet particles at a world position. */
public class PacketJet implements IMessage {

    public double x, y, z;
    public int count;
    public float scale;
    /** true = 跳起顶盖块上方的白色烟团（向上扩散消散） */
    public boolean puff;

    public PacketJet() {
    }

    public PacketJet(double x, double y, double z, int count, float scale) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.count = count;
        this.scale = scale;
    }

    public PacketJet(double x, double y, double z, int count, float scale, boolean puff) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.count = count;
        this.scale = scale;
        this.puff = puff;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        x = buf.readDouble();
        y = buf.readDouble();
        z = buf.readDouble();
        count = buf.readInt();
        scale = buf.readFloat();
        puff = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeInt(count);
        buf.writeFloat(scale);
        buf.writeBoolean(puff);
    }

    public static class Handler implements IMessageHandler<PacketJet, IMessage> {

        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketJet msg, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                if (msg.puff) ClientEffects.spawnLidPuff(msg.x, msg.y, msg.z, msg.count);
                else ClientEffects.spawnJet(msg.x, msg.y, msg.z, msg.count, msg.scale);
            });
            return null;
        }
    }
}
