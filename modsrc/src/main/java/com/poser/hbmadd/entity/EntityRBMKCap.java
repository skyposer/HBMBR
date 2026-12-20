package com.poser.hbmadd.entity;

import com.poser.hbmadd.HbmAdd;
import com.poser.hbmadd.rbmk.CapLayout;
import com.poser.hbmadd.show.ShowManager;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;

import java.nio.charset.StandardCharsets;

/**
 * 整块顶盖板实体 —— 流程参考 HBMZZ 的 EntityRbmkLid。
 *
 * <p>演出结束、蒸汽爆炸那一刻创建：布局字符串随生成包发给客户端，
 * 服务端负责物理和姿态，客户端按同步的 YAW / PITCH 整体旋转绘制。</p>
 *
 * <p>整场戏两发：</p>
 * <ol>
 *   <li><b>第一发</b>：盖板从堆顶以 {@link #LAUNCH_VY} 竖直向上飞，重力
 *       {@link #GRAVITY}，并被系绳限制在反应堆自己的正上方（半径 = 板半宽 + 2），
 *       保证它落回堆芯而不是旁边的田里；第一次落地 = 第二次爆炸（氢爆）的引信，
 *       然后以 {@link #REBLAST_VY} 再次弹起，并带一点横向扰动。</li>
 *   <li><b>第二发</b>：再次落地后放一次小爆炸收尾，板子按落地速度决定平躺还是
 *       斜插进残骸里，永久留在原地冒烟。</li>
 * </ol>
 *
 * <p>它故意不是 EntityFallingBlock：下落方块落地会重新放成方块，
 * 这里落地只改自己的位姿和触发爆炸，从不改世界方块。</p>
 */
public class EntityRBMKCap extends Entity implements IEntityAdditionalSpawnData {

    // ===== 和 HBMZZ RbmkTiming 一致的飞行参数 =====
    /** 第一发向上的初速度（格/tick），顶点约 60 格 */
    public static final double LAUNCH_VY = 3.2D;
    /** 第二次弹起的速度——比第一发更猛，因为堆芯在下面炸了 */
    public static final double REBLAST_VY = 4.25D;
    /** 每 tick 重力 */
    public static final double GRAVITY = 0.08D;
    /** 水平阻尼 */
    public static final double DRAG = 0.97D;
    /** 垂直阻尼（几乎不掉速度，像块盖板那样掉下来） */
    public static final double DRAG_Y = 0.995D;
    /** 最快下落速度，防止一 tick 穿过反应堆 */
    public static final double MAX_FALL = 2.5D;
    /** 回家系绳额外留的余量（格） */
    public static final double HOME_PAD = 2.0D;
    /** 飞太久强制落地 */
    public static final int FLIGHT_LIMIT = 400;
    /** 落地后冒烟时长（ticks） */
    public static final int REST_TICKS = 1200;

    private static final DataParameter<String> LAYOUT =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.STRING);
    private static final DataParameter<Boolean> SETTLED =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.BOOLEAN);
    /** 第二次落地后趴在堆芯上等氢爆的状态（不是最终落地） */
    private static final DataParameter<Boolean> RESTING =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.BOOLEAN);
    private static final DataParameter<Float> SPIN =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.FLOAT);
    private static final DataParameter<Float> YAW =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.FLOAT);
    private static final DataParameter<Float> PITCH =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.FLOAT);
    private static final DataParameter<Integer> AGE =
            EntityDataManager.createKey(EntityRBMKCap.class, DataSerializers.VARINT);

    /** 已经弹起来几次。2 是全部剧本，3 只会在坏落地时出现 */
    private int launches;
    /** 飞行中累加；落地后重新从 0 开始 */
    private int age;
    /** 氢爆是否已经炸过（炸过之后的落地就是最终落地） */
    private boolean h2Done;
    /** 正趴在堆芯上等氢爆（settling 的中间态） */
    private boolean resting;
    private boolean settling;
    private int settledFor;
    /** 最终落地的目标俯仰：侧躺约 ±90°，平躺 0 */
    private float settleTargetPitch;
    /** 侧躺落地时为 true（每个 tick 把盖板慢慢倒向侧面，而不是瞬间翻过去） */
    private boolean fallingOver;
    private float spinSpeed;
    private String pendingLayout = "";

    /** 板子来自哪台反应堆，以及它最多能偏出去多远 */
    private double homeX;
    private double homeZ;
    private double homeRadius = 8.0D;
    /** 第二次落地后为 true，之后不再被系绳拉回去 */
    private boolean released;

    public EntityRBMKCap(World world) {
        super(world);
        this.noClip = true;
        this.preventEntitySpawning = false;
        this.setSize(1.0F, 0.25F);
    }

    public EntityRBMKCap(World world, double x, double y, double z, String layout) {
        this(world);
        this.pendingLayout = layout == null ? "" : layout;
        this.homeX = x;
        this.homeZ = z;
        // 系绳半径跟着板子自己的宽度走：9x9 的堆扔出来的板子有九格宽，
        // 不能用一个固定半径把它勒在柱顶边缘
        this.homeRadius = CapLayout.radius(this.pendingLayout) + HOME_PAD;
        // 构造时就把布局写进 DataManager：实体追踪器可能在下一 tick 之前
        // 就发出生成包，writeSpawnData 读的就是这个值，不能等 onUpdate 再补
        this.dataManager.set(LAYOUT, this.pendingLayout);
        this.setPosition(x, y, z);
        this.motionX = 0.0D;
        this.motionY = LAUNCH_VY;
        this.motionZ = 0.0D;
        this.spinSpeed = (this.rand.nextBoolean() ? 1.0F : -1.0F) * (1.2F + this.rand.nextFloat());
    }

    @Override
    protected void entityInit() {
        this.dataManager.register(LAYOUT, "");
        this.dataManager.register(SETTLED, Boolean.FALSE);
        this.dataManager.register(RESTING, Boolean.FALSE);
        this.dataManager.register(SPIN, Float.valueOf(0.0F));
        this.dataManager.register(YAW, Float.valueOf(0.0F));
        this.dataManager.register(PITCH, Float.valueOf(0.0F));
        this.dataManager.register(AGE, Integer.valueOf(0));
    }

    /**
     * 生成包在客户端第一 tick 之前送到。单独于 NBT 是因为生成包不带 NBT：
     * 不在这里把布局塞进去，板子到客户端就是空字符串，什么都画不出来。
     */
    @Override
    public void readSpawnData(ByteBuf buffer) {
        if (buffer.readableBytes() < 4) {
            return;
        }
        int length = Math.min(buffer.readInt(), Math.min(buffer.readableBytes(), 8192));
        if (length <= 0) {
            return;
        }
        byte[] bytes = new byte[length];
        buffer.readBytes(bytes);
        if (!this.world.isRemote) {
            return;
        }
        String layout = new String(bytes, StandardCharsets.UTF_8);
        this.pendingLayout = layout;
        this.dataManager.set(LAYOUT, layout);
    }

    @Override
    public void writeSpawnData(ByteBuf buffer) {
        byte[] bytes = this.dataManager.get(LAYOUT).getBytes(StandardCharsets.UTF_8);
        int length = Math.min(bytes.length, 8192);
        buffer.writeInt(length);
        buffer.writeBytes(bytes, 0, length);
    }

    @Override
    public void onUpdate() {
        // Entity.onUpdate 会复制上一 tick 位置/旋转并累加 ticksExisted，
        // 这些正是渲染器插值要用的
        super.onUpdate();

        if (!this.dataManager.get(LAYOUT).equals(this.pendingLayout) && !this.pendingLayout.isEmpty()) {
            this.dataManager.set(LAYOUT, this.pendingLayout);
        }

        if (this.world.isRemote) {
            // 客户端：跟随服务端同步的 yaw 和翻滚。姿态在服务端算好，
            // 这样两个人看同一块板子看到的是同一个姿势
            this.rotationYaw = this.dataManager.get(YAW).floatValue();
            this.rotationPitch = this.dataManager.get(PITCH).floatValue();
            return;
        }

        if (this.settling) {
            tickSettled();
            return;
        }

        try {
            tickFlight();
        } catch (Throwable broken) {
            // 板子只是一块带着爆炸的布景；自己 tick 坏了就让它消失并写日志，
            // 别把服务器拖停
            report("flight", broken);
            setDead();
        }
    }

    private void tickFlight() {
        this.age++;
        this.motionY -= GRAVITY;
        if (this.motionY < -MAX_FALL) {
            // 终端速度：0.08/0.995 的积分器会一直加速到 16 格/tick，
            // 板子会直接穿过它本来要砸的反应堆
            this.motionY = -MAX_FALL;
        }
        this.motionX *= DRAG;
        this.motionZ *= DRAG;
        this.motionY *= DRAG_Y;

        this.posX += this.motionX;
        this.posY += this.motionY;
        this.posZ += this.motionZ;

        // 在第二次被掀出去之前，把板子按在自己的反应堆上方。
        // 第一次落地是第二次爆炸的引信；板子飘到山谷里就会在野外引爆
        if (!this.released && this.homeRadius > 0.0D) {
            double dx = this.posX - this.homeX;
            double dz = this.posZ - this.homeZ;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance > this.homeRadius) {
                double nx = dx / distance;
                double nz = dz / distance;
                this.posX = this.homeX + nx * this.homeRadius;
                this.posZ = this.homeZ + nz * this.homeRadius;
                double outward = this.motionX * nx + this.motionZ * nz;
                if (outward > 0.0D) {
                    this.motionX -= nx * outward;
                    this.motionZ -= nz * outward;
                }
            }
        }

        this.rotationYaw += this.spinSpeed;
        this.rotationPitch = MathHelper.clamp(this.rotationPitch + this.spinSpeed * 0.35F, -40.0F, 40.0F);
        syncPose();

        // 上下都拖着尾迹：还在冒热气的顶盖板
        if (this.age % 2 == 0) {
            this.world.spawnParticle(EnumParticleTypes.SMOKE_LARGE,
                    this.posX + (this.rand.nextDouble() - 0.5D) * 2.2D,
                    this.posY + 0.2D,
                    this.posZ + (this.rand.nextDouble() - 0.5D) * 2.2D,
                    0.0D, 0.04D, 0.0D);
        }
        if (this.age % 3 == 0) {
            // 盖口下面还在烧：火舌和偶尔溅出的熔滴往上舔
            double fx = this.posX + (this.rand.nextDouble() - 0.5D) * 2.5D;
            double fz = this.posZ + (this.rand.nextDouble() - 0.5D) * 2.5D;
            this.world.spawnParticle(EnumParticleTypes.FLAME, fx, this.posY - 0.8D, fz,
                    0.0D, 0.06D + this.rand.nextDouble() * 0.06D, 0.0D);
            if (this.rand.nextInt(3) == 0) {
                this.world.spawnParticle(EnumParticleTypes.LAVA, fx, this.posY - 0.6D, fz,
                        0.0D, 0.10D, 0.0D);
            }
        }

        if (this.age > FLIGHT_LIMIT) {
            land();
            return;
        }
        double top = groundTop();
        if (top != Double.NEGATIVE_INFINITY && this.motionY <= 0.0D && this.posY <= top + 0.35D) {
            this.posY = top + 0.06D;
            land();
        }
    }

    private void tickSettled() {
        this.settledFor++;
        // 侧躺：每 tick 倒几度，慢慢砸到侧面，看起来像整块板子失去支撑翻过去
        if (this.fallingOver) {
            float delta = this.settleTargetPitch - this.rotationPitch;
            if (Math.abs(delta) > 0.25F) {
                float step = Math.min(Math.abs(delta), 7.0F);
                this.rotationPitch += Math.signum(delta) * step;
                syncPose();
            } else {
                this.rotationPitch = this.settleTargetPitch;
                this.fallingOver = false;
                syncPose();
            }
        }
        // 冒烟是"刚落地还烫"的余韵，冒一会儿就停；盖子本身永远留着
        if (this.settledFor < REST_TICKS && this.settledFor % 4 == 0) {
            this.world.spawnParticle(EnumParticleTypes.SMOKE_NORMAL,
                    this.posX + (this.rand.nextDouble() - 0.5D) * 3.0D,
                    this.posY + 0.4D,
                    this.posZ + (this.rand.nextDouble() - 0.5D) * 3.0D,
                    0.0D, 0.06D, 0.0D);
        }
        // 世界重载丢了演出状态、氢爆永远不会来的兜底：趴够了就当作落地收尾
        if (this.resting && this.settledFor > 240) {
            this.resting = false;
            this.dataManager.set(RESTING, Boolean.FALSE);
            this.dataManager.set(SETTLED, Boolean.TRUE);
            syncPose();
        }
    }

    /**
     * 落地。第一次落地是引信，第二次落地只是停下。
     *
     * <p>第二次爆炸是"被落地砸出来"的，不是定时器：板子拍在堆芯上，堆芯回应。
     * 也正因如此第二次弹起更猛——它是被一颗正在向上炸开的堆芯顶出去的，
     * 而不是靠最初那一下硬抬。</p>
     */
    private void land() {
        // 落地瞬间的下坠速度（正数）。决定这次是"平躺"还是"扎进残骸里"
        double impact = -this.motionY;
        this.motionX = 0.0D;
        this.motionY = 0.0D;
        this.motionZ = 0.0D;
        this.launches++;
        if (this.launches == 1) {
            // 蒸汽爆炸扔上去后第一次落回堆芯：直接趴在堆芯上等氢爆，不再自己弹起来。
            // 氢爆到点时由 ShowManager.hydrogenExplosion 调 hydrogenKick() 再掀飞一次
            this.resting = true;
            this.settling = true;
            this.settledFor = 0;
            this.dataManager.set(RESTING, Boolean.TRUE);
            this.rotationPitch = 0.0F;
            syncPose();
            playAt(SoundEvents.BLOCK_ANVIL_LAND, 1.5F, 0.7F);
            return;
        }
        if (this.launches == 2 && !this.h2Done) {
            // 第二次落回堆芯，但氢爆还没到 200 tick：先趴在堆芯上冒烟等着，
            // 到点由 hydrogenKick() 被氢爆重新掀起来
            this.resting = true;
            this.settling = true;
            this.settledFor = 0;
            this.dataManager.set(RESTING, Boolean.TRUE);
            syncPose();
            playAt(SoundEvents.BLOCK_ANVIL_LAND, 1.5F, 0.7F);
            return;
        }
        // 最终落地：氢爆把它掀起来之后最后一次砸下来（或氢爆已经炸过）
        ShowManager.onLidImpact(this, 2);
        this.released = true;
        this.resting = false;
        this.settling = true;
        this.settledFor = 0;
        this.dataManager.set(RESTING, Boolean.FALSE);
        this.dataManager.set(SETTLED, Boolean.TRUE);
        // 侧躺落地：整块板子几乎是立起来砸在残骸上的，概率比平躺更高。
        // 立起来时盖板沿 Z 的半宽变成高度，所以要把它抬到"边上刚好着地"，
        // 否则整块板子会有一半陷进地面里。
        boolean sideLanding = this.rand.nextFloat() < 0.62F;
        this.rotationYaw = this.rand.nextFloat() * 360.0F;
        if (sideLanding) {
            float sign = this.rand.nextBoolean() ? 1.0F : -1.0F;
            this.settleTargetPitch = sign * (84.0F + this.rand.nextFloat() * 10.0F);
            this.fallingOver = true;
            double half = CapLayout.halfDepth(this.layout());
            this.posY = Math.max(0.0D, this.posY - 0.06D + half * 0.94D);
            this.world.spawnParticle(EnumParticleTypes.BLOCK_CRACK,
                    this.posX, this.posY - half * 0.6D, this.posZ,
                    0.0D, 0.15D, 0.0D, net.minecraft.block.Block.getStateId(
                            net.minecraft.init.Blocks.STONE.getDefaultState()));
        } else if (impact > 1.15D) {
            // 砸得狠但没侧翻：板子斜插进残骸里
            this.settleTargetPitch = 18.0F + this.rand.nextFloat() * 16.0F;
            this.fallingOver = true;
            this.posY = Math.max(0.0D, this.posY - 0.35D);
            this.world.spawnParticle(EnumParticleTypes.BLOCK_CRACK,
                    this.posX, this.posY + 0.1D, this.posZ,
                    0.0D, 0.15D, 0.0D, net.minecraft.block.Block.getStateId(
                            net.minecraft.init.Blocks.STONE.getDefaultState()));
        } else {
            this.settleTargetPitch = 0.0F;
            this.fallingOver = false;
            this.rotationPitch = 0.0F;
        }
        syncPose();
    }

    /**
     * 氢爆把顶盖再次掀飞（由 ShowManager.hydrogenExplosion 调用）。
     * 不管顶盖当时是在堆芯上趴着还是已经落定，都再弹一次；之后的落地就是最终落地。
     */
    public void hydrogenKick() {
        if (this.world == null || this.world.isRemote) {
            return;
        }
        this.h2Done = true;
        this.settling = false;
        this.resting = false;
        this.dataManager.set(RESTING, Boolean.FALSE);
        this.settledFor = 0;
        this.motionY = Math.max(this.motionY, REBLAST_VY);
        this.motionX += (this.rand.nextDouble() - 0.5D) * 0.55D;
        this.motionZ += (this.rand.nextDouble() - 0.5D) * 0.55D;
        this.spinSpeed = (this.rand.nextBoolean() ? 1.0F : -1.0F) * (1.8F + this.rand.nextFloat());
        this.rotationPitch = 0.0F;
        this.age = 0;
        this.released = true;
        syncPose();
        playAt(SoundEvents.ENTITY_GENERIC_EXPLODE, 6.0F, 0.45F);
    }

    /**
     * 板子脚下最高的实体表面；悬在空气上时返回负无穷。
     * 五点采样而不是只测中心：三格宽的板子中心碰巧在洞上时，
     * 也应该能被边缘托住；只等中心到地面才停会半边陷进山里。
     */
    private double groundTop() {
        double best = Double.NEGATIVE_INFINITY;
        int[][] spread = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] offset : spread) {
            BlockPos probe = new BlockPos(this.posX + offset[0], this.posY - 0.1D, this.posZ + offset[1]);
            if (!this.world.isBlockLoaded(probe)) {
                continue;
            }
            for (int depth = 0; depth < 6; depth++) {
                BlockPos at = probe.down(depth);
                net.minecraft.block.state.IBlockState state = this.world.getBlockState(at);
                if (state.getBlock().isAir(state, this.world, at)) {
                    continue;
                }
                net.minecraft.util.math.AxisAlignedBB box = state.getCollisionBoundingBox(this.world, at);
                if (box == null || box.maxY <= 0.0D) {
                    continue;
                }
                double surface = at.getY() + box.maxY;
                // 只认脚下的地面：探针从 posY-0.1 往下扫，墙、横梁、残骸柱
                // 的顶面可能比板子脚底还高，不能当成地面把板子吸上去
                if (surface > this.posY + 0.35D) {
                    continue;
                }
                best = Math.max(best, surface);
                break;
            }
        }
        return best;
    }

    private void syncPose() {
        this.dataManager.set(YAW, Float.valueOf(this.rotationYaw));
        this.dataManager.set(PITCH, Float.valueOf(this.rotationPitch));
        this.dataManager.set(SPIN, Float.valueOf(this.spinSpeed));
        this.dataManager.set(AGE, Integer.valueOf(this.age));
    }

    public String layout() {
        return this.dataManager.get(LAYOUT);
    }

    public boolean isSettled() {
        return this.dataManager.get(SETTLED).booleanValue();
    }

    /** 趴在堆芯上等氢爆的中间状态 */
    public boolean isResting() {
        return this.dataManager.get(RESTING).booleanValue();
    }

    /** 已经弹起几次（1 = 第一发，2 = 第二发已落地） */
    public int launches() {
        return this.launches;
    }

    private void playAt(SoundEvent sound, float volume, float pitch) {
        this.world.playSound((net.minecraft.entity.player.EntityPlayer) null,
                this.posX, this.posY, this.posZ, sound, SoundCategory.BLOCKS, volume, pitch);
    }

    /**
     * 可见范围：默认按实体碰撞箱算，对一块扁平盖板来说只有两格——
     * 板子会在看它掉下来的玩家几步外凭空消失
     */
    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return new AxisAlignedBB(this.posX - 24.0D, this.posY - 8.0D, this.posZ - 24.0D,
                this.posX + 24.0D, this.posY + 40.0D, this.posZ + 24.0D);
    }

    @Override
    public boolean isInRangeToRenderDist(double distance) {
        return distance < 256.0D * 256.0D;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    private static void report(String where, Throwable broken) {
        if (HbmAdd.LOG != null) {
            HbmAdd.LOG.error("RBMK lid " + where + " failed; the plate is removed", broken);
        }
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        compound.setString("Layout", this.dataManager.get(LAYOUT));
        compound.setBoolean("Settled", this.settling);
        compound.setInteger("Launches", this.launches);
        compound.setInteger("SettledFor", this.settledFor);
        compound.setFloat("Spin", this.spinSpeed);
        // 记上锚点，免得半空读盘的板子回到世界原点被系绳勒住
        compound.setDouble("HomeX", this.homeX);
        compound.setDouble("HomeZ", this.homeZ);
        compound.setDouble("HomeRadius", this.homeRadius);
        compound.setBoolean("Released", this.released);
        compound.setBoolean("H2Done", this.h2Done);
        compound.setBoolean("Resting", this.resting);
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        String layout = compound.getString("Layout");
        this.pendingLayout = layout;
        this.dataManager.set(LAYOUT, layout);
        this.settling = compound.getBoolean("Settled");
        this.dataManager.set(SETTLED, Boolean.valueOf(this.settling));
        this.launches = compound.getInteger("Launches");
        this.settledFor = compound.getInteger("SettledFor");
        this.spinSpeed = compound.getFloat("Spin");
        this.homeX = compound.hasKey("HomeX") ? compound.getDouble("HomeX") : this.posX;
        this.homeZ = compound.hasKey("HomeZ") ? compound.getDouble("HomeZ") : this.posZ;
        this.homeRadius = compound.hasKey("HomeRadius") ? compound.getDouble("HomeRadius")
                : CapLayout.radius(layout) + HOME_PAD;
        this.released = compound.getBoolean("Released");
        this.h2Done = compound.getBoolean("H2Done");
        this.resting = compound.getBoolean("Resting");
        this.dataManager.set(RESTING, Boolean.valueOf(this.resting));
    }
}
