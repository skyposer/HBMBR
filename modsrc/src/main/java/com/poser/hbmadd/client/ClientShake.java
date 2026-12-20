package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 客户端冲击波：镜头抖动 + 快捷栏位移 + 贴地向外扩散的尘土环。
 * 参考 YSB-NOYB/HBMZZ-MOD 的 com.hbmzz.client.ClientShake。
 */
public final class ClientShake {

    private static final class Wave {
        final double x, y, z;
        final float intensity, range;
        final int duration;
        final boolean ring;
        final double seed;
        int age;

        Wave(double x, double y, double z, float intensity, float range, int duration, boolean ring) {
            this.x = x; this.y = y; this.z = z;
            this.intensity = intensity; this.range = range;
            this.duration = Math.max(1, duration);
            this.ring = ring;
            this.seed = (x * 12.9898D + y * 78.233D + z * 37.719D) % (Math.PI * 2.0D);
        }

        double falloff() {
            EntityPlayer player = Minecraft.getMinecraft().player;
            if (player == null) return 0.0D;
            double distance = Math.sqrt(player.getDistanceSq(this.x, this.y, this.z));
            double f = MathHelper.clamp(1.0D - distance / this.range, 0.0D, 1.0D);
            return f * f;
        }

        double life() {
            double t = 1.0D - (double) this.age / (double) this.duration;
            return t * t;
        }
    }

    private static final List<Wave> WAVES = new ArrayList<Wave>();
    private static boolean hotbarShifted;

    private ClientShake() {
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.register(new ClientShake());
    }

    /** 网络包入口（netty 线程），切回客户端主线程再加入波动列表。 */
    public static void onShake(double x, double y, double z,
                               float intensity, float range, int duration, boolean ring) {
        final float safeIntensity = MathHelper.clamp(intensity, 0.0F, 24.0F);
        final float safeRange = MathHelper.clamp(range, 4.0F, 512.0F);
        final int safeDuration = MathHelper.clamp(duration, 1, 400);
        if (safeIntensity <= 0.0F) return;
        final double px = x, py = y, pz = z;
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                WAVES.add(new Wave(px, py, pz, safeIntensity, safeRange, safeDuration, ring));
                while (WAVES.size() > 6) WAVES.remove(0);
            }
        });
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WAVES.isEmpty()) return;
        for (Iterator<Wave> it = WAVES.iterator(); it.hasNext(); ) {
            Wave wave = it.next();
            wave.age++;
            if (wave.ring) emitRing(wave);
            if (wave.age >= wave.duration) it.remove();
        }
    }

    private void emitRing(Wave wave) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) return;
        double progress = (double) wave.age / (double) wave.duration;
        double radius = wave.range * 0.30D * Math.pow(progress, 0.65D);
        if (radius < 0.5D) return;
        int points = Math.max(12, 48 - (int) (progress * 24.0D));
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0D) * i / points;
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            mc.world.spawnParticle(EnumParticleTypes.CLOUD,
                    wave.x + dx * radius, wave.y + 0.2D, wave.z + dz * radius,
                    dx * 0.35D, 0.02D, dz * 0.35D);
        }
    }

    @SubscribeEvent
    public void onCamera(EntityViewRenderEvent.CameraSetup event) {
        if (WAVES.isEmpty()) return;
        float partial = (float) event.getRenderPartialTicks();
        double yaw = 0.0D, pitch = 0.0D, roll = 0.0D;
        for (Wave wave : WAVES) {
            double amplitude = wave.intensity * wave.falloff() * wave.life();
            if (amplitude <= 0.0001D) continue;
            double phase = wave.seed + (wave.age + partial) * 0.9D;
            yaw += Math.sin(phase * 1.7D) * amplitude * 0.55D;
            pitch += Math.sin(phase * 2.3D + 1.1D) * amplitude * 0.65D;
            roll += Math.sin(phase * 1.3D + 2.2D) * amplitude * 1.15D;
        }
        event.setYaw(event.getYaw() + (float) yaw);
        event.setPitch(event.getPitch() + (float) pitch);
        event.setRoll(event.getRoll() + (float) roll);
    }

    @SubscribeEvent
    public void onOverlayPre(RenderGameOverlayEvent.Pre event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.HOTBAR || WAVES.isEmpty()) return;
        float[] offset = guiOffset();
        if (offset[0] == 0.0F && offset[1] == 0.0F) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate(offset[0], offset[1], 0.0F);
        hotbarShifted = true;
    }

    @SubscribeEvent
    public void onOverlayPost(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.HOTBAR || !hotbarShifted) return;
        GlStateManager.popMatrix();
        hotbarShifted = false;
    }

    private static float[] guiOffset() {
        double x = 0.0D, y = 0.0D;
        for (Wave wave : WAVES) {
            double amplitude = wave.intensity * wave.falloff() * wave.life();
            if (amplitude <= 0.0001D) continue;
            double phase = wave.seed + wave.age * 1.15D;
            x += Math.sin(phase * 2.1D + 0.7D) * amplitude * 1.5D;
            y += Math.sin(phase * 1.9D + 2.9D) * amplitude * 1.2D;
        }
        return new float[]{(float) x, (float) y};
    }
}
