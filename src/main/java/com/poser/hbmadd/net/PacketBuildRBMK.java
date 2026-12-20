package com.poser.hbmadd.net;

import com.poser.hbmadd.item.ItemRBMKBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** Client -> server: 玩家在菜单里选择 9 格或 17 格测试反应堆后生成。 */
public class PacketBuildRBMK implements IMessage {

    public int x, y, z;
    public int mode; // 0 = 9 格示例，1 = 17 格示例

    public PacketBuildRBMK() {
    }

    public PacketBuildRBMK(int x, int y, int z, int mode) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.mode = mode;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        mode = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(x);
        buf.writeInt(y);
        buf.writeInt(z);
        buf.writeInt(mode);
    }

    public static class Handler implements IMessageHandler<PacketBuildRBMK, IMessage> {
        @Override
        public IMessage onMessage(final PacketBuildRBMK msg, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    ItemRBMKBuilder.buildFromMenu(player, player.getServerWorld(),
                            new BlockPos(msg.x, msg.y, msg.z), msg.mode);
                }
            });
            return null;
        }
    }
}
