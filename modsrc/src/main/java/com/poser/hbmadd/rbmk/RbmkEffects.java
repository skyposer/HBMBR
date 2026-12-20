package com.poser.hbmadd.rbmk;

import net.minecraft.util.EnumParticleTypes;
import net.minecraft.world.World;

/**
 * RBMK 爆炸的非爆炸本体粒子效果 —— 参考 YSB-NOYB/HBMZZ-MOD 的 com.hbmzz.rbmk.RbmkEffects。
 * 白闪 + 地面尘环 + 蒸汽柱，不画蘑菇云（蘑菇云会挡住飞出去的顶盖）。
 */
public final class RbmkEffects {

    private RbmkEffects() {
    }

    /** 白色爆炸核心：6 个大爆炸粒子 + 46 个爆炸粒子 + 28 个向上舔的火舌。 */
    public static void flash(World world, double x, double y, double z, float power) {
        if (world == null) return;
        double scale = Math.max(1.0D, power * 0.16D);
        for (int i = 0; i < 6; i++) {
            world.spawnParticle(EnumParticleTypes.EXPLOSION_HUGE,
                    x + jitter(world, scale), y + jitter(world, scale * 0.6D), z + jitter(world, scale),
                    0.0D, 0.0D, 0.0D);
        }
        for (int i = 0; i < 46; i++) {
            double dx = world.rand.nextGaussian() * scale * 0.55D;
            double dy = Math.abs(world.rand.nextGaussian()) * scale * 0.45D;
            double dz = world.rand.nextGaussian() * scale * 0.55D;
            world.spawnParticle(EnumParticleTypes.EXPLOSION_LARGE, x + dx, y + dy, z + dz, 0.0D, 0.0D, 0.0D);
        }
        for (int i = 0; i < 28; i++) {
            double dx = world.rand.nextGaussian() * scale * 0.4D;
            double dz = world.rand.nextGaussian() * scale * 0.4D;
            world.spawnParticle(EnumParticleTypes.FLAME, x + dx, y + world.rand.nextDouble() * scale, z + dz,
                    dx * 0.03D, 0.28D + world.rand.nextDouble() * 0.3D, dz * 0.03D);
        }
    }

    /** 贴地扩散的冲击波尘环（一圈，不是球；不会像蘑菇云）。 */
    public static void dustRing(World world, double x, double y, double z, double radius) {
        if (world == null) return;
        int points = 48;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0D) * i / points;
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            double r = radius * (0.35D + world.rand.nextDouble() * 0.15D);
            world.spawnParticle(EnumParticleTypes.CLOUD,
                    x + dx * r, y + 0.25D, z + dz * r, dx * 0.55D, 0.03D, dz * 0.55D);
            world.spawnParticle(EnumParticleTypes.SMOKE_LARGE,
                    x + dx * r * 0.9D, y + 0.45D, z + dz * r * 0.9D, dx * 0.4D, 0.05D, dz * 0.4D);
        }
    }

    /** 锅炉泄压一样的蒸汽柱：带上升速度，偶发大烟。 */
    public static void steam(World world, double x, double y, double z, double spread, int count, double lift) {
        if (world == null) return;
        for (int i = 0; i < count; i++) {
            double ox = jitter(world, spread);
            double oz = jitter(world, spread);
            world.spawnParticle(EnumParticleTypes.CLOUD,
                    x + ox, y + world.rand.nextDouble() * 0.4D, z + oz,
                    jitter(world, 0.09D), lift * (0.55D + world.rand.nextDouble() * 0.7D), jitter(world, 0.09D));
            if (world.rand.nextInt(5) == 0) {
                world.spawnParticle(EnumParticleTypes.SMOKE_LARGE,
                        x + ox * 1.2D, y + 0.3D, z + oz * 1.2D,
                        jitter(world, 0.06D), lift * 0.8D, jitter(world, 0.06D));
            }
        }
    }

    private static double jitter(World world, double scale) {
        return (world.rand.nextDouble() - 0.5D) * 2.0D * scale;
    }
}
