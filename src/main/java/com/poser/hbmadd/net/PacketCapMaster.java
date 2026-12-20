package com.poser.hbmadd.net;

import com.poser.hbmadd.client.CapMasterState;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Server -> client：顶盖主体（不可见）的基准点与当前位置 */
public class PacketCapMaster implements IMessage {

    public double baseX, baseY, baseZ;
    public double posX, posY, posZ;
    public boolean active;

    public PacketCapMaster() {
    }

    public PacketCapMaster(double baseX, double baseY, double baseZ,
                           double posX, double posY, double posZ, boolean active) {
        this.baseX = baseX;
        this.baseY = baseY;
        this.baseZ = baseZ;
        this.posX = posX;
        this.posY = posY;
        this.posZ = posZ;
        this.active = active;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        baseX = buf.readDouble();
        baseY = buf.readDouble();
        baseZ = buf.readDouble();
        posX = buf.readDouble();
        posY = buf.readDouble();
        posZ = buf.readDouble();
        active = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeDouble(baseX);
        buf.writeDouble(baseY);
        buf.writeDouble(baseZ);
        buf.writeDouble(posX);
        buf.writeDouble(posY);
        buf.writeDouble(posZ);
        buf.writeBoolean(active);
    }

    public static class Handler implements IMessageHandler<PacketCapMaster, IMessage> {

        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(PacketCapMaster msg, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                CapMasterState.baseX = msg.baseX;
                CapMasterState.baseY = msg.baseY;
                CapMasterState.baseZ = msg.baseZ;
                CapMasterState.posX = msg.posX;
                CapMasterState.posY = msg.posY;
                CapMasterState.posZ = msg.posZ;
                CapMasterState.active = msg.active;
            });
            return null;
        }
    }
}
