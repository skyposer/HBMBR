package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 爆炸后堆芯顶部的持续黑烟发射器（客户端）。
 * 样式和生成节奏照搬 Cursed Addon 的 RBMKDebrisSmokeTE：
 *   t = sqrt(scale)
 *   每 tick timer++，timer > t 时生成 1 个 ParticleRBMKSmoke
 *   baseScale = scale，maxScale = scale*3
 *   寿命 = 100*scale^0.75 + rand(50*scale^0.75)
 *   lift = 0.65
 * 服务端只需要周期性重发 PacketReactorSmoke 让新进入的玩家也能看到。
 */
public final class RbmkSmokeFx {

    private static final class Emitter {
        final double x, y, z;
        final float scale;
        final int dim;
        int timer;

        Emitter(double x, double y, double z, float scale, int dim) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.scale = scale;
            this.dim = dim;
        }
    }

    private static final List<Emitter> EMITTERS = new ArrayList<Emitter>();

    private RbmkSmokeFx() {
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.register(new RbmkSmokeFx());
    }

    /** 网络包入口：切回客户端主线程，同一位置重复收到不会叠出多个发射器。 */
    public static void add(final double x, final double y, final double z, final float scale) {
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                Minecraft mc = Minecraft.getMinecraft();
                int dim = mc.world == null ? 0 : mc.world.provider.getDimension();
                for (Emitter e : EMITTERS) {
                    if (e.dim == dim && Math.abs(e.x - x) < 2.0D && Math.abs(e.y - y) < 3.0D
                            && Math.abs(e.z - z) < 2.0D) {
                        return;
                    }
                }
                EMITTERS.add(new Emitter(x, y, z, Math.max(1.0F, scale), dim));
            }
        });
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || EMITTERS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) return;
        int dim = mc.world.provider.getDimension();
        for (Emitter e : EMITTERS) {
            if (e.dim != dim) continue;
            double t = Math.pow(e.scale, 0.5D);
            if (e.timer++ > t) {
                e.timer = 0;
                ParticleRBMKSmoke smoke = new ParticleRBMKSmoke(mc.world, e.x, e.y, e.z);
                smoke.setBaseScale(e.scale);
                smoke.setMaxScale(e.scale * 3.0F);
                double sc = Math.pow(e.scale, 0.75D);
                smoke.setLife((int) (100.0D * sc) + mc.world.rand.nextInt((int) (50.0D * sc)) + 1);
                smoke.setLift(0.65F);
                mc.effectRenderer.addEffect(smoke);
            }
        }
    }
}
