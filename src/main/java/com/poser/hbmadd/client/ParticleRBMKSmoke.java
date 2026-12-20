package com.poser.hbmadd.client;

import com.hbm.main.client.NTMClientRegistry;
import com.hbm.particle.ParticleCoolingTower;
import com.hbm.render.util.NTMBufferBuilder;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;

/**
 * 融毁后反应堆顶部持续冒出的黑烟。
 * 参考 Leafia's Cursed Addon（NTM-Cursed-Addon）的：
 * com.leafia.contents.machines.reactors.rbmk.debris.ParticleRBMKSmoke ——
 * 继承 HBM 的粒子基类，每个粒子由 6 个随机高斯偏移的 contrail 面片组成；
 * 色调随机压到 0 ~ 0.4（黑烟），底面积 baseScale，随寿命增长到 maxScale；
 * 一起向上抬升并带随机横向漂移，父类每 tick 将透明度从 0.25 线性淡出到 0。
 */
public class ParticleRBMKSmoke extends ParticleCoolingTower {

    private float baseScale = 1.0F;
    private float maxScale = 1.0F;

    public ParticleRBMKSmoke(World world, double x, double y, double z) {
        super(world, x, y, z);
    }

    public void setBaseScale(float f) {
        this.baseScale = f;
    }

    public void setMaxScale(float f) {
        this.maxScale = f;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        // Cursed Addon：尺寸按年龄/寿命的 1.5 次方增长，越冒越大
        particleScale = baseScale + (maxScale - baseScale)
                * (float) Math.pow((float) particleAge / Math.max(1, particleMaxAge), 1.5D);
    }

    @Override
    public int getFXLayer() {
        return 1;
    }

    @Override
    public void renderParticle(BufferBuilder buffer, Entity entityIn, float partialTicks,
                               float rotationX, float rotationZ, float rotationYZ,
                               float rotationXY, float rotationXZ) {
        GlStateManager.depthMask(true);
        // 方案一：直接复用 HBM 的 contrail 粒子图集
        this.particleTexture = NTMClientRegistry.contrail;
        float f = this.particleTexture.getMinU();
        float f1 = this.particleTexture.getMaxU();
        float f2 = this.particleTexture.getMinV();
        float f3 = this.particleTexture.getMaxV();
        float f4 = 0.75F * this.particleScale;

        Random urandom = new Random(this.hashCode());
        NTMBufferBuilder fastBuffer = (NTMBufferBuilder) buffer;
        for (int ii = 0; ii < 6; ii++) {
            float f5 = (float) ((this.prevPosX + (this.posX - this.prevPosX) * (double) partialTicks - interpPosX)
                    + urandom.nextGaussian() * 0.5D);
            float f6 = (float) ((this.prevPosY + (this.posY - this.prevPosY) * (double) partialTicks - interpPosY)
                    + urandom.nextGaussian() * 0.5D);
            float f7 = (float) ((this.prevPosZ + (this.posZ - this.prevPosZ) * (double) partialTicks - interpPosZ)
                    + urandom.nextGaussian() * 0.5D);

            // 0 ~ 0.4 的灰黑色，每个面片再随机一点亮度差
            this.particleRed = this.particleGreen = this.particleBlue = urandom.nextFloat() * 0.4F;

            int i = this.getBrightnessForRender(partialTicks);
            int j = i >> 16 & 65535;
            int k = i & 65535;
            Vec3d[] avec3d = new Vec3d[]{
                    new Vec3d(-rotationX * f4 - rotationXY * f4, -rotationZ * f4, -rotationYZ * f4 - rotationXZ * f4),
                    new Vec3d(-rotationX * f4 + rotationXY * f4, rotationZ * f4, -rotationYZ * f4 + rotationXZ * f4),
                    new Vec3d(rotationX * f4 + rotationXY * f4, rotationZ * f4, rotationYZ * f4 + rotationXZ * f4),
                    new Vec3d(rotationX * f4 - rotationXY * f4, -rotationZ * f4, rotationYZ * f4 - rotationXZ * f4)
            };

            if (this.particleAngle != 0.0F) {
                float f8 = this.particleAngle + (this.particleAngle - this.prevParticleAngle) * partialTicks;
                float f9 = MathHelper.cos(f8 * 0.5F);
                float f10 = MathHelper.sin(f8 * 0.5F) * (float) cameraViewDir.x;
                float f11 = MathHelper.sin(f8 * 0.5F) * (float) cameraViewDir.y;
                float f12 = MathHelper.sin(f8 * 0.5F) * (float) cameraViewDir.z;
                Vec3d vec3d = new Vec3d(f10, f11, f12);

                for (int l = 0; l < 4; ++l) {
                    avec3d[l] = vec3d.scale(2.0D * avec3d[l].dotProduct(vec3d))
                            .add(avec3d[l].scale((double) (f9 * f9) - vec3d.dotProduct(vec3d)))
                            .add(vec3d.crossProduct(avec3d[l]).scale((double) (2.0F * f9)));
                }
            }

            int packedColor = NTMBufferBuilder.packColor(this.particleRed, this.particleGreen, this.particleBlue, this.particleAlpha);
            int packedLightmap = NTMBufferBuilder.packLightmap(j, k);
            fastBuffer.appendParticlePositionTexColorLmap(f5 + (float) avec3d[0].x, f6 + (float) avec3d[0].y, f7 + (float) avec3d[0].z, f1, f3, packedColor, packedLightmap);
            fastBuffer.appendParticlePositionTexColorLmap(f5 + (float) avec3d[1].x, f6 + (float) avec3d[1].y, f7 + (float) avec3d[1].z, f1, f2, packedColor, packedLightmap);
            fastBuffer.appendParticlePositionTexColorLmap(f5 + (float) avec3d[2].x, f6 + (float) avec3d[2].y, f7 + (float) avec3d[2].z, f, f2, packedColor, packedLightmap);
            fastBuffer.appendParticlePositionTexColorLmap(f5 + (float) avec3d[3].x, f6 + (float) avec3d[3].y, f7 + (float) avec3d[3].z, f, f3, packedColor, packedLightmap);
        }
        GlStateManager.depthMask(false);
    }
}
