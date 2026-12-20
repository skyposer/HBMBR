package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.world.World;

import java.util.Random;

/** Client-side particle helpers (steam jets, mushroom cloud puffs). */
public class ClientEffects {

    private static final Random RAND = new Random();

    public static void spawnJet(double x, double y, double z, int count, float scale) {
        World world = Minecraft.getMinecraft().world;
        if (world == null) return;
        for (int i = 0; i < count; i++) {
            double vx = (RAND.nextDouble() - 0.5D) * 0.25D * scale;
            double vz = (RAND.nextDouble() - 0.5D) * 0.25D * scale;
            double vy = 0.25D + RAND.nextDouble() * 0.55D * scale;
            world.spawnParticle(EnumParticleTypes.CLOUD, true,
                    x + (RAND.nextDouble() - 0.5D) * 0.6D,
                    y + RAND.nextDouble() * 0.3D,
                    z + (RAND.nextDouble() - 0.5D) * 0.6D,
                    vx, vy, vz);
        }
    }

    /** 跳起的小顶盖块正上方的白色烟团：向上飘、向外扩散、自然消散 */
    public static void spawnLidPuff(double x, double y, double z, int count) {
        World world = Minecraft.getMinecraft().world;
        if (world == null) return;
        int n = Math.max(1, count);
        double baseAngle = RAND.nextDouble() * Math.PI * 2.0D;
        for (int i = 0; i < n; i++) {
            double a = baseAngle + RAND.nextDouble() * Math.PI * 2.0D;
            double r = 0.01D + RAND.nextDouble() * 0.05D;
            double out = 0.025D + RAND.nextDouble() * 0.065D;
            double vx = Math.cos(a) * out;
            double vz = Math.sin(a) * out;
            double vy = 0.18D + RAND.nextDouble() * 0.24D;
            world.spawnParticle(EnumParticleTypes.CLOUD, true,
                    x + Math.cos(a) * r, y + RAND.nextDouble() * 0.03D, z + Math.sin(a) * r,
                    vx, vy, vz);
        }
    }

    public static void spawnMushroom(double x, double y, double z, double radius) {
        World world = Minecraft.getMinecraft().world;
        if (world == null) return;
        int puffs = 220;
        for (int i = 0; i < puffs; i++) {
            double a = RAND.nextDouble() * Math.PI * 2.0D;
            double r = RAND.nextDouble() * radius * 0.35D;
            double speed = 0.35D + RAND.nextDouble() * 0.9D;
            double vx = Math.cos(a) * speed;
            double vz = Math.sin(a) * speed;
            double vy = 0.9D + RAND.nextDouble() * 1.6D;
            world.spawnParticle(EnumParticleTypes.CLOUD, true,
                    x + Math.cos(a) * r, y + 0.5D + RAND.nextDouble() * 2.0D, z + Math.sin(a) * r,
                    vx, vy, vz);
        }
        for (int i = 0; i < 10; i++) {
            world.spawnParticle(EnumParticleTypes.EXPLOSION_HUGE, true, x, y + 1.0D + i * 1.5D, z, 0, 0, 0);
        }
    }
}
