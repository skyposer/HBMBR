package com.poser.hbmadd.show;

import com.hbm.blocks.machine.rbmk.RBMKBase;
import com.hbm.handler.radiation.ChunkRadiationManager;
import com.hbm.inventory.fluid.tank.FluidTankNTM;
import com.hbm.lib.HBMSoundHandler;
import com.hbm.tileentity.machine.rbmk.RBMKDials;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase;
import com.poser.hbmadd.block.BlockLidPlate;
import com.poser.hbmadd.Config;
import com.poser.hbmadd.util.SteamHelper;
import com.poser.hbmadd.HbmAdd;
import com.poser.hbmadd.entity.EntityRBMKCap;
import com.poser.hbmadd.rbmk.CapLayout;
import com.poser.hbmadd.net.PacketCoverAnim;
import com.poser.hbmadd.net.PacketJet;
import com.poser.hbmadd.net.PacketBlueBeam;
import com.poser.hbmadd.net.PacketReactorSmoke;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.GameRules;
import net.minecraftforge.fml.common.network.NetworkRegistry.TargetPoint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ShowManager {

    private static final Map<Integer, ShowState> SHOWS = new HashMap<>();
    private static int scanTick = 0;
    private static int smokeSyncTick = 0;
    private static int bodyPipeSyncTick = 0;
    /** 爆炸后持续 5 分钟的蓝色辐射光柱（服务端计时，每 5 秒重发一次让后进入的玩家也能看到） */
    private static final int BLUE_BEAM_TICKS = 6000;
    private static final Map<Integer, List<BeamState>> BEAMS = new HashMap<>();

    private static final class BeamState {
        final double x, y, z;
        int ticksLeft;
        BeamState(double x, double y, double z, int ticksLeft) {
            this.x = x; this.y = y; this.z = z; this.ticksLeft = ticksLeft;
        }
    }

    private static void addBlueBeam(World world, double x, double y, double z, int ticks) {
        int dim = world.provider.getDimension();
        List<BeamState> list = BEAMS.get(dim);
        if (list == null) {
            list = new ArrayList<>();
            BEAMS.put(dim, list);
        }
        for (BeamState b : list) {
            if (Math.abs(b.x - x) < 1.5D && Math.abs(b.y - y) < 1.5D && Math.abs(b.z - z) < 1.5D) {
                b.ticksLeft = Math.max(b.ticksLeft, ticks);
                sendBeam(world, b.x, b.y, b.z, b.ticksLeft);
                return;
            }
        }
        BeamState beam = new BeamState(x, y, z, ticks);
        list.add(beam);
        sendBeam(world, x, y, z, ticks);
    }

    private static void sendBeam(World world, double x, double y, double z, int ticks) {
        try {
            HbmAdd.NET.sendToAllAround(new PacketBlueBeam(x, y, z, ticks),
                    new TargetPoint(world.provider.getDimension(), x, y, z, 512));
        } catch (Throwable ignored) {
        }
    }

    private static void tickBeams(World world) {
        int dim = world.provider.getDimension();
        List<BeamState> list = BEAMS.get(dim);
        if (list == null || list.isEmpty()) return;
        for (java.util.Iterator<BeamState> it = list.iterator(); it.hasNext(); ) {
            BeamState b = it.next();
            b.ticksLeft--;
            if (b.ticksLeft <= 0) {
                it.remove();
                continue;
            }
            if (b.ticksLeft % 100 == 0) {
                sendBeam(world, b.x, b.y, b.z, b.ticksLeft);
            }
            // 光柱期间持续向上方泄漏辐射
            if (b.ticksLeft % 20 == 0) {
                try {
                    ChunkRadiationManager.proxy.incrementRad(world,
                            new BlockPos((int) Math.floor(b.x), (int) Math.floor(b.y + 6.0D), (int) Math.floor(b.z)),
                            Config.leakRadPerTick * 2.0F);
                } catch (Throwable ignored) {
                }
            }
        }
        if (list.isEmpty()) BEAMS.remove(dim);
    }

    public static void tick(World world) {
        tickBeams(world);
        tickReactorSmokes(world);
        tickBodyPipes(world);
        boolean doScan = (++scanTick % 10) == 0;
        int dim = world.provider.getDimension();
        ShowState running = SHOWS.get(dim);
        if (running != null) {
            running.tick(world);
            if (running.done) SHOWS.remove(dim);
            return;
        }
        if (!Config.enableShow || !doScan) return;
        TileEntityRBMKBase trigger = findTrigger(world);
        if (trigger != null) {
            ShowState state = new ShowState(world, trigger);
            if (!state.cols.isEmpty()) {
                SHOWS.put(dim, state);
            }
        }
    }

    public static boolean isShowRunning(World world) {
        ShowState s = SHOWS.get(world.provider.getDimension());
        return s != null && !s.done;
    }

    /** /gamerule startToMeltdown <秒>：满足动画条件后播放多久再蒸汽爆炸（默认 20 秒） */
    public static int startToMeltdownTicks(World world) {
        int seconds = 20;
        try {
            GameRules rules = world.getGameRules();
            if (rules.hasRule("startToMeltdown")) {
                seconds = rules.getInt("startToMeltdown");
            }
        } catch (Throwable ignored) {
        }
        seconds = Math.max(0, Math.min(3600, seconds));
        return Math.max(1, seconds * 20);
    }

    /** /gamerule meltdownToEnd <秒>：蒸汽爆炸到氢气爆炸的间隔（默认 10 秒） */
    public static int meltdownToEndTicks(World world) {
        int seconds = 10;
        try {
            GameRules rules = world.getGameRules();
            if (rules.hasRule("meltdownToEnd")) {
                seconds = rules.getInt("meltdownToEnd");
            }
        } catch (Throwable ignored) {
        }
        seconds = Math.max(0, Math.min(3600, seconds));
        return seconds * 20;
    }

    private static void sendReactorSmoke(World world, int dim, double x, double y, double z, float scale) {
        try {
            HbmAdd.NET.sendToAllAround(new PacketReactorSmoke(x, y, z, scale),
                    new TargetPoint(dim, x, y, z, 320.0D));
        } catch (Throwable ignored) {
        }
    }

    private static void addReactorSmoke(World world, double x, double y, double z, float scale) {
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        ReactorSmokeData data = ReactorSmokeData.get(world);
        if (data != null) data.add(dim, x, y, z, scale);
        sendReactorSmoke(world, dim, x, y, z, scale);
    }

    /** 每 100 tick 重发一次黑烟发射点，让后进入附近的玩家也能看到；存档里持久保留。 */
    private static void tickReactorSmokes(World world) {
        ReactorSmokeData data = ReactorSmokeData.get(world);
        if (data == null || data.entries().isEmpty()) return;
        if ((++smokeSyncTick % 100) != 0) return;
        int dim = world.provider.getDimension();
        for (ReactorSmokeData.Entry e : data.entries()) {
            if (e.dim == dim) sendReactorSmoke(world, e.dim, e.x, e.y, e.z, e.scale);
        }
    }

    private static void sendBodyPipes(World world, int dim, int height, int[] cores, int elapsed,
                                       double cx, double cy, double cz) {
        try {
            HbmAdd.NET.sendToAllAround(new com.poser.hbmadd.net.PacketBodyPipes(height, cores, elapsed),
                    new TargetPoint(dim, cx, cy, cz, 320.0D));
        } catch (Throwable ignored) {
        }
    }

    /** 蒸汽爆炸：把这次参与的所有柱芯位置存进存档并发给附近客户端，让主体通道管从底部抽上来。 */
    private static void addBodyPipes(World world, java.util.List<BlockPos> positions, int height) {
        if (world == null || world.isRemote || positions == null || positions.isEmpty()) return;
        int n = positions.size();
        int[] cores = new int[n * 3];
        double cx = 0.0D, cz = 0.0D;
        for (int i = 0; i < n; i++) {
            BlockPos p = positions.get(i);
            cores[i * 3] = p.getX();
            cores[i * 3 + 1] = p.getY();
            cores[i * 3 + 2] = p.getZ();
            cx += p.getX() + 0.5D;
            cz += p.getZ() + 0.5D;
        }
        cx /= n;
        cz /= n;
        int dim = world.provider.getDimension();
        BodyPipeData data = BodyPipeData.get(world);
        if (data != null) data.add(dim, height, cores, cx, 0.0D, cz, world.getTotalWorldTime());
        sendBodyPipes(world, dim, height, cores, 0, cx, 0.0D, cz);
    }

    /** 每 100 tick 重发一次主体管道，后进入附近的玩家也能看到；存档里持久保留。 */
    private static void tickBodyPipes(World world) {
        BodyPipeData data = BodyPipeData.get(world);
        if (data == null || data.entries().isEmpty()) return;
        if ((++bodyPipeSyncTick % 100) != 0) return;
        int dim = world.provider.getDimension();
        for (BodyPipeData.Entry e : data.entries()) {
            if (e.dim != dim) continue;
            int elapsed = (int) Math.max(0L, Math.min(1000000L, world.getTotalWorldTime() - e.startTick));
            sendBodyPipes(world, dim, e.height, e.cores, elapsed, e.cx, e.cy, e.cz);
        }
    }

    /** 给范围内所有客户端发冲击波消息（镜头抖动 + 尘环） */
    public static void shake(World world, double x, double y, double z,
                             float intensity, float range, int duration, boolean ring) {
        HbmAdd.NET.sendToAllAround(new com.poser.hbmadd.net.PacketShake(x, y, z, intensity, range, duration, ring),
                new TargetPoint(world.provider.getDimension(), x, y, z, Math.max(64.0F, range)));
    }

    /**
     * 顶盖实体落地时回调（参考 HBMZZ 的 RbmkSurge.onLidImpact）。
     * 第一次落地引爆氢爆，第二次落地小爆炸收尾。
     */
    public static void onLidImpact(EntityRBMKCap lid, int launches) {
        if (lid == null || lid.world == null || lid.world.isRemote) return;
        World world = lid.world;
        ShowState state = SHOWS.get(world.provider.getDimension());
        if (state != null && state.cap == lid) {
            state.onLidImpact(lid, launches);
            return;
        }
        // 世界重载后 ShowState 丢了：最后一次落地的小爆炸补上，别让盖子白砸一下
        if (launches > 1) {
            world.createExplosion(null, lid.posX, lid.posY + 0.5D, lid.posZ,
                    (float) Math.max(4.0D, Config.h2ExplosionPower * 0.22D), true);
        }
    }

    private static TileEntityRBMKBase findTrigger(World world) {
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            if (!(te instanceof TileEntityRBMKBase)) continue;
            TileEntityRBMKBase base = (TileEntityRBMKBase) te;
            if (base.isInvalid()) continue;
            IBlockState bst = world.getBlockState(base.getPos());
            if (!(bst.getBlock() instanceof RBMKBase) || bst.getBlock().getMetaFromState(bst) < 12) continue;

            // 与动画播放条件一致：柱体过热（>=80% 耐热）或蒸汽通道 >=80% 就启动演出
            if (base.heat >= base.maxHeat() * 0.80D) return base;

            if (base instanceof com.hbm.tileentity.machine.rbmk.TileEntityRBMKRod) {
                com.hbm.tileentity.machine.rbmk.TileEntityRBMKRod rod =
                        (com.hbm.tileentity.machine.rbmk.TileEntityRBMKRod) base;
                if (rod.hasRod && base.heat >= base.maxHeat() * 0.80D) return base;
            }

            FluidTankNTM steam = SteamHelper.steamTank(te);
            if (steam != null && steam.getMaxFill() > 0 && steam.getFill() >= steam.getMaxFill() * 0.80D) {
                return base;
            }
        }
        return null;
    }

    // ===== 朋友 HBMZZ-MOD 的跳动动画接入 =====
    // 参考 YSB-NOYB/HBMZZ-MOD 的 RbmkParts.jump / RbmkTiming.jumpDamage：
    // 往 Cursed Edition 附属加在 TileEntityRBMKBase 上的 leafia$damage 字段写
    // 240 -> 1150 的平方根曲线，由它负责实际跳动渲染。
    private static boolean jumpFieldResolved;
    private static java.lang.reflect.Field leafiaJumpField;

    private static java.lang.reflect.Field resolveJumpField() {
        if (jumpFieldResolved) return leafiaJumpField;
        jumpFieldResolved = true;
        try {
            java.lang.reflect.Field f = TileEntityRBMKBase.class.getDeclaredField("leafia$damage");
            f.setAccessible(true);
            leafiaJumpField = f;
        } catch (Throwable ignored) {
            leafiaJumpField = null;
        }
        return leafiaJumpField;
    }

    private static boolean writeJumpDamage(TileEntityRBMKBase col, int damage) {
        java.lang.reflect.Field f = resolveJumpField();
        if (f == null) return false;
        try {
            f.setInt(col, Math.max(0, Math.min(1150, damage)));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 平方根曲线：开头轻抖，最后一刻最猛（240 -> 1150，不碰 1200 熔毁线） */
    private static int jumpDamageAt(int elapsed, int totalTicks) {
        int span = Math.max(1, totalTicks);
        if (elapsed <= 0) return 240;
        if (elapsed >= span) return 1150;
        double progress = (double) elapsed / (double) span;
        double eased = Math.sqrt(progress);
        return (int) Math.round(240 + (1150 - 240) * eased);
    }

    private static java.lang.reflect.Field friendJumpHeightField;
    private static boolean friendJumpHeightTried;

    /**
     * Cursed Edition 的跳动高度：柱芯 TE 上的 leafia$jumpHeight（格）。
     * 有它的时候顶盖的碰撞体积跟着它上下移动；没有这个附属就返回 0。
     */
    private static double readFriendJumpHeight(World world, BlockPos colPos) {
        try {
            if (!friendJumpHeightTried) {
                friendJumpHeightTried = true;
                try {
                    java.lang.reflect.Field f = TileEntityRBMKBase.class.getDeclaredField("leafia$jumpHeight");
                    f.setAccessible(true);
                    friendJumpHeightField = f;
                } catch (Throwable t) {
                    friendJumpHeightField = null;
                }
            }
            if (friendJumpHeightField == null) return 0.0D;
            IBlockState cs = world.getBlockState(colPos);
            if (!(cs.getBlock() instanceof RBMKBase)) return 0.0D;
            if (cs.getBlock().getMetaFromState(cs) < 12) return 0.0D; // 只认真柱芯，别在虚拟柱体上摸 TE
            TileEntity te = world.getTileEntity(colPos);
            if (te == null) return 0.0D;
            double h = friendJumpHeightField.getDouble(te);
            if (Double.isNaN(h) || h <= 0.0D) return 0.0D;
            return Math.min(h, 2.0D);
        } catch (Throwable ignored) {
            return 0.0D;
        }
    }

    public static class ShowState {

        public final Set<TileEntityRBMKBase> cols = new HashSet<>();
        public final List<BlockPos> columnPositions = new ArrayList<>();
        public final List<BlockPos> animatedPositions = new ArrayList<>();
        /** 外围一圈的柱子：保持不动 */
        public final List<BlockPos> perimeterPositions = new ArrayList<>();
        public final Set<BlockPos> perimeterSet = new HashSet<>();
        /** 内部候选柱：随机抽取 */
        public final List<BlockPos> interiorPool = new ArrayList<>();
        /** 内部被抽中的柱 -> 本次起跳的全局 age */
        public final Map<BlockPos, Integer> startAges = new HashMap<>();
        /** 每根柱本次跳起的是顶盖 4 个通道区域中的哪一个（0..3） */
        public final Map<BlockPos, Integer> jumpParts = new HashMap<>();
        /** 每根柱本次跳起是否喷白烟（50% 概率） */
        public final Map<BlockPos, Boolean> jumpSmoke = new HashMap<>();
        /** 上一 tick 的跳动高度，用来检测落地并播放铁质碰撞声 */
        public final Map<BlockPos, Double> lastJump = new HashMap<>();
        public int nextPickAge = 1;
        /** 当前满足条件（过热或蒸汽满 80%）的柱子数，用来决定抽取速度与数量 */
        public int eligibleCount = 0;
        /** 只要有一根柱子满足条件就进入动画状态；全部退出条件后动画结束 */
        public boolean animationActive = false;
        /** 演出开始时从世界上摘下来的实体盖板位置（每个都是 1x1 一块） */
        public final List<BlockPos> lidTiles = new ArrayList<>();
        public final Map<BlockPos, Integer> delays = new HashMap<>();
        public final Map<BlockPos, Integer> seeds = new HashMap<>();

        public int showTicks = Config.showTicks;
        public int minX, maxX, minZ, maxZ;
        public int topY;
        public int age;
        public int stage;
        public int stage1Age;
        public int h2Timer;
        public int doneTimer;
        public boolean done;
        public EntityRBMKCap cap;

        /** 顶盖主体（不可见）：所有盖板按 自身位置 + (主体 - 基准) 实时摆 */
        public double capBaseX, capBaseY, capBaseZ;
        public double capX, capY, capZ;
        public double capVX, capVY, capVZ;
        public boolean capFlying = false;
        public int capSync = 0;

        public ShowState(World world, TileEntityRBMKBase trigger) {
            showTicks = startToMeltdownTicks(world);
            collect(world, trigger);
            if (cols.isEmpty()) return;

            minX = maxX = trigger.getPos().getX();
            minZ = maxZ = trigger.getPos().getZ();
            topY = trigger.getPos().getY();
            int height = RBMKDials.getColumnHeight(world);

            for (TileEntityRBMKBase col : cols) {
                minX = Math.min(minX, col.getPos().getX());
                maxX = Math.max(maxX, col.getPos().getX());
                minZ = Math.min(minZ, col.getPos().getZ());
                maxZ = Math.max(maxZ, col.getPos().getZ());
                topY = Math.max(topY, col.getPos().getY() + height);

                BlockPos coverPos = col.getPos();
                columnPositions.add(coverPos);
                delays.put(coverPos, world.rand.nextInt(36));
                seeds.put(coverPos, world.rand.nextInt(10000));
            }

            // 把所有已经放上去的盖板方块摘下来，改由渲染层按跳动高度重画；
            // 没放盖板的通道就这么露着，本来就在漏辐射
            int lidHeight = RBMKDials.getColumnHeight(world);
            for (TileEntityRBMKBase col : cols) {
                BlockPos lidPos = col.getPos().up(lidHeight + 1);
                IBlockState ls = world.getBlockState(lidPos);
                if (ls.getBlock() instanceof BlockLidPlate) {
                    // 物理盖板方块留着（还是方块），只把状态切成演出态：模型隐藏，渲染层按跳动高度画
                    world.setBlockState(lidPos, ls.withProperty(BlockLidPlate.SHOW, true), 2);
                } else if (ls.getBlock().isAir(ls, world, lidPos) && HbmAdd.LID_PLATE != null) {
                    // 演出开始前没来得及补物理盖板的通道：这里直接补一块（同样只负责碰撞体积，
                    // 外观还是 CoverRenderer 画的），保证动画时顶盖有整方块碰撞体积
                    world.setBlockState(lidPos,
                            HbmAdd.LID_PLATE.getDefaultState().withProperty(BlockLidPlate.SHOW, true), 2);
                } else {
                    // 烘焙在柱子里的原版盖照旧摘成无盖（TE 安全保护），
                    // 所有柱子顶盖本来都由 CoverRenderer 绘制，演出时改按跳动高度画
                    IBlockState cs = world.getBlockState(col.getPos());
                    if (cs.getBlock() instanceof RBMKBase
                            && RBMKBase.metaToLid(cs.getBlock().getMetaFromState(cs)) > 0) {
                        com.poser.hbmadd.event.WorldHandler.clearLidSafely(world, col.getPos());
                    }
                }
                lidTiles.add(lidPos);
            }

            // 外围一圈（包围盒边缘）不动；所有内部柱子都是候选池。
            // 只要有一根柱子满足条件，全部进入动画状态，随后根据满足条件的数量从内部随机抽选；
            // 所有柱子都退出条件后动画才结束。
            perimeterPositions.clear();
            perimeterSet.clear();
            interiorPool.clear();
            for (TileEntityRBMKBase col : cols) {
                BlockPos cp = col.getPos();
                if (!hasLidTileAt(world, cp, lidHeight)) continue;
                boolean perimeter = cp.getX() == minX || cp.getX() == maxX
                        || cp.getZ() == minZ || cp.getZ() == maxZ;
                if (perimeter) {
                    perimeterPositions.add(cp);
                    perimeterSet.add(cp);
                } else {
                    interiorPool.add(cp);
                }
            }
            updateAnimationState();
            animatedPositions.clear();
            animatedPositions.addAll(interiorPool);

            if (world.rand.nextInt(4) == 0) {
                world.playSound(null, minX + 0.5D, topY, minZ + 0.5D, SoundEvents.ENTITY_WITHER_SPAWN,
                        SoundCategory.BLOCKS, 6.0F, 0.35F);
            }
        }

        private boolean hasLidTileAt(World world, BlockPos colPos, int height) {
            BlockPos lidPos = colPos.up(height + 1);
            for (BlockPos t : lidTiles) {
                if (t.equals(lidPos)) return true;
            }
            return false;
        }

        private void collect(World world, TileEntityRBMKBase start) {
            ArrayDeque<TileEntityRBMKBase> queue = new ArrayDeque<>();
            queue.add(start);
            cols.add(start);
            while (!queue.isEmpty()) {
                TileEntityRBMKBase cur = queue.poll();
                BlockPos p = cur.getPos();
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    BlockPos n = p.add(d[0], 0, d[1]);
                    IBlockState ns = world.getBlockState(n);
                    // 先确认是带 TE 的真柱芯（meta >= 12），避免 getTileEntity 在虚拟柱体上凭空造一个空白 TE
                    if (!(ns.getBlock() instanceof RBMKBase) || ns.getBlock().getMetaFromState(ns) < 12) continue;
                    TileEntity te = world.getTileEntity(n);
                    if (te instanceof TileEntityRBMKBase && !((TileEntityRBMKBase) te).isInvalid()) {
                        TileEntityRBMKBase nb = (TileEntityRBMKBase) te;
                        if (cols.add(nb)) queue.add(nb);
                    }
                }
            }
        }

        /** 演出进度 0..1 */
        public double showProgress() {
            return Math.max(0.0D, Math.min(1.0D, age / (double) Math.max(1, showTicks)));
        }

        /** 外围柱子：从开场一直循环跳到爆炸，越接近爆炸跳得越高一点 */
        public double perimeterJumpAt(int localAge) {
            if (localAge < 0) return 0.0D;
            int cycle = Config.hopTicks + Config.hopRest;
            int t = localAge % cycle;
            if (t >= Config.hopTicks) return 0.0D;
            int hop = localAge / cycle;
            double u = t / (double) Config.hopTicks;
            double peak = 0.20D + Math.min(4, hop) * 0.06D + 0.10D * showProgress();
            return Math.min(0.9D, peak * 4.0D * u * (1.0D - u));
        }

        /** 内部被随机抽中的柱子：每次抽中只跳一下（起跳→落地），落地后才可能被再次抽中 */
        public double burstJumpAt(int localAge) {
            if (localAge < 0) return 0.0D;
            int cycle = Config.hopTicks + Config.hopRest;
            if (localAge >= cycle) return 0.0D;
            int t = localAge;
            if (t >= Config.hopTicks) return 0.0D;
            double u = t / (double) Config.hopTicks;
            // 随着演出时间推进，跳起高度逐渐变高：开场约 0.22 格，爆炸前最高约 0.7 格
            double peak = 0.22D + 0.48D * showProgress();
            return Math.min(0.70D, peak * 4.0D * u * (1.0D - u));
        }

        /** 单根柱子是否满足播放条件：过热（>=80% 耐热）或蒸汽通道 >=80% */
        private boolean meetsPlayCondition(TileEntityRBMKBase col) {
            if (col.heat >= col.maxHeat() * 0.80D) return true;
            FluidTankNTM tank = SteamHelper.steamTank(col);
            return tank != null && tank.getMaxFill() > 0 && tank.getFill() >= tank.getMaxFill() * 0.8D;
        }

        /** 只要有一根满足条件就进入动画状态；全部退出满足条件后动画结束 */
        private void updateAnimationState() {
            int count = 0;
            for (TileEntityRBMKBase col : cols) {
                if (meetsPlayCondition(col)) count++;
            }
            eligibleCount = count;
            animationActive = count > 0;
        }

        /** 满足条件的柱子越多，抽取间隔越短（12 根约 20 tick，48 根约 5 tick） */
        private int pickInterval() {
            return Math.max(3, Math.min(20, (int) Math.round(20.0D * 12.0D / Math.max(12, eligibleCount))));
        }

        /** 每批按满足条件数量随机抽取内部柱：开始 5%，爆炸前 20% */
        private void pickInterior(World world) {
            if (interiorPool.isEmpty() || eligibleCount <= 0) return;
            double frac = 0.05D + 0.15D * showProgress();
            int want = Math.max(1, (int) Math.ceil(eligibleCount * frac));
            if (want > interiorPool.size()) want = interiorPool.size();
            List<BlockPos> available = new ArrayList<>();
            int cycle = Config.hopTicks + Config.hopRest;
            int busyTicks = cycle; // 一跳动画结束前不会被再次抽中
            for (BlockPos p : interiorPool) {
                Integer st = startAges.get(p);
                if (st == null || age - st >= busyTicks) available.add(p);
            }
            if (available.isEmpty()) available.addAll(interiorPool);
            int picked = 0;
            while (picked < want && !available.isEmpty()) {
                BlockPos p = available.remove(world.rand.nextInt(available.size()));
                // 同一批抽中的柱子起跳时间也互相错开一点，不要整齐划一同时起跳
                int jitter = world.rand.nextInt(Math.max(1, Math.min(5, Config.hopTicks / 4 + 1)));
                startAges.put(p, age + jitter);
                jumpParts.put(p, world.rand.nextInt(4));
                jumpSmoke.put(p, world.rand.nextInt(2) == 0);
                picked++;
            }
        }

        public void tick(World world) {
            age++;

            if (stage == 0) {
                showTicks = startToMeltdownTicks(world);
                // 演出期间锁住温度，别让主模组提前熔毁
                for (TileEntityRBMKBase col : cols) {
                    double cap = col.maxHeat() * 0.94D;
                    if (col.heat > cap) col.heat = cap;
                }

                int cycle = Config.hopTicks + Config.hopRest;
                int height = RBMKDials.getColumnHeight(world);

                updateAnimationState();
                boolean friendJump = resolveJumpField() != null;
                if (friendJump) {
                    // 朋友 HBMZZ-MOD 的动画：每根柱子仍走 240 -> 1150 的平方根曲线，
                    // 但用每个柱子自带的随机延迟错开起播时间，避免所有柱子同一 tick 一起开始跳动
                    int maxDelay = Math.max(0, Math.min(40, showTicks / 4));
                    for (TileEntityRBMKBase col : cols) {
                        int rawDelay = delays.getOrDefault(col.getPos(), 0);
                        int delay = maxDelay <= 0 ? 0 : (rawDelay * (maxDelay + 1)) / 36;
                        int localAge = age - delay;
                        int span = Math.max(1, showTicks - delay);
                        int dmg = localAge <= 0 ? 240 : jumpDamageAt(localAge, span);
                        writeJumpDamage(col, dmg);
                    }
                } else if (animationActive && age >= nextPickAge) {
                    // 没有 Cursed Edition 时保留原来的随机抽取兜底
                    pickInterior(world);
                    nextPickAge = age + pickInterval();
                }

                // 每一块顶盖（包括不跳的那些）都要持续收到跳动高度：烘焙顶盖已被摘掉隐藏，
                // 没有 JUMPS 条目的位置渲染层不会补画，必须全部下发（不跳的发 0）
                boolean sendJumpPacket = (age & 1) == 1;
                for (BlockPos lidP : lidTiles) {
                    BlockPos colPos = lidP.down(height + 1);
                    double prevJump = lastJump.getOrDefault(colPos, 0.0D);
                    double jump = 0.0D;
                    double collideJump = 0.0D;
                    int part = -1;
                    if (friendJump) {
                        jump = 0.0D; // 交给 Cursed Edition 的 column 动画，渲染层不再自己抬盖
                        // 碰撞体积要跟着顶盖一起上下：读 Cursed Edition 的跳动高度 leafia$jumpHeight
                        collideJump = readFriendJumpHeight(world, colPos);
                    } else if (perimeterSet.contains(colPos)) {
                        jump = 0.0D;
                    } else if (startAges.containsKey(colPos)) {
                        jump = burstJumpAt(age - startAges.get(colPos));
                        collideJump = jump;
                        if (jump > 0.02D) part = jumpParts.getOrDefault(colPos, -1);
                    }
                    // 跳起的小顶盖块在上升阶段，从其正上方喷出白色烟团：向上飘、扩散、消散
                    if (!friendJump && part >= 0 && startAges.containsKey(colPos)
                            && jumpSmoke.getOrDefault(colPos, false)) {
                        int localAge = age - startAges.get(colPos);
                        int hop = Math.max(4, Config.hopTicks);
                        int t1 = 2;
                        int t2 = Math.max(t1 + 1, hop / 4);
                        int t3 = Math.max(t2 + 1, hop / 2);
                        if (localAge == t1 || localAge == t2 || localAge == t3) {
                            double qx = lidP.getX() + 0.5D + ((part & 1) == 0 ? -0.25D : 0.25D);
                            double qz = lidP.getZ() + 0.5D + (((part >> 1) & 1) == 0 ? -0.25D : 0.25D);
                            double qy = lidP.getY() + 1.02D + jump;
                            HbmAdd.NET.sendToAllAround(new PacketJet(qx, qy, qz, 2, 0.35F, true),
                                    new TargetPoint(world.provider.getDimension(), qx, qy, qz, 96));
                        }
                    }
                    // 本次跳动刚落回原位：播低沉铁质落地碰撞声（按区域中心位置响）
                    if (!friendJump && prevJump > 0.02D && jump <= 0.02D) {
                        playLidLandingSound(world, lidP, jumpParts.getOrDefault(colPos, -1));
                    }
                    lastJump.put(colPos, jump);
                    // 碰撞体积高度：服务端每 tick 更新，客户端每 2 tick 随包同步
                    com.poser.hbmadd.rbmk.LidJump.set(lidP, collideJump);
                    if (sendJumpPacket) {
                        HbmAdd.NET.sendToAllAround(new PacketCoverAnim(lidP, jump, collideJump, part),
                                new TargetPoint(world.provider.getDimension(), lidP.getX(), lidP.getY(), lidP.getZ(), 96));
                    }
                }
                if (sendJumpPacket) {
                    // 参考 HBMZZ 的 vent：倒计时期间每根柱子持续喷蒸汽（每 2 tick 一次）
                    for (BlockPos lidP : lidTiles) {
                        if (!world.isBlockLoaded(lidP)) continue;
                        com.poser.hbmadd.rbmk.RbmkEffects.steam(world,
                                lidP.getX() + 0.5D, lidP.getY() + 1.0D, lidP.getZ() + 0.5D,
                                0.35D, 2, 0.34D);
                    }
                    if (age % 10 == 1 && !lidTiles.isEmpty()) {
                        BlockPos ap = lidTiles.get(0);
                        world.playSound(null, ap.getX() + 0.5D, ap.getY() + 0.5D, ap.getZ() + 0.5D,
                                SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 1.4F, 0.55F);
                    }
                }

                // 只在"这一跳刚刚离地"的那一 tick 喷汽 + 响，落地休息时不响（朋友的跳动模式不逐根播）
                if (!friendJump) {
                    for (Map.Entry<BlockPos, Integer> en : new ArrayList<>(startAges.entrySet())) {
                        int local = age - en.getValue();
                        if (local >= 0 && local % cycle == 0 && local / cycle < 1) {
                            joyJetSound(world, en.getKey());
                        }
                    }
                }

                if (age >= showTicks) {
                    firstExplosion(world);
                }
                return;
            }

            if (stage == 1) {
                // 爆炸后跳动动画不结束：在氢爆把柱体熔毁之前，继续把跳动幅度拉满
                if (resolveJumpField() != null) {
                    for (TileEntityRBMKBase col : cols) {
                        writeJumpDamage(col, 1150);
                    }
                }
                // 盖子没了但堆芯还完整，先把温度压住，别让主模组在氢爆之前自己熔了
                for (TileEntityRBMKBase col : cols) {
                    double capHeat = col.maxHeat() * 0.94D;
                    if (col.heat > capHeat) col.heat = capHeat;
                }
                // 结构还在、盖子没了：这段时间反应堆持续往周边漏辐射
                int cx = (minX + maxX) / 2;
                int cz = (minZ + maxZ) / 2;
                for (int dx = -3; dx <= 3; dx += 3) {
                    for (int dz = -3; dz <= 3; dz += 3) {
                        ChunkRadiationManager.proxy.incrementRad(world,
                                new BlockPos(cx + dx, topY, cz + dz), Config.leakRadPerTick);
                    }
                }
                // 蒸汽爆炸到氢气爆炸之间：所有还存有蒸汽的蒸汽通道向上喷白色烟雾，
                // 同时持续消耗蒸汽储量（按剩余时间均匀扣减，到氢爆前基本排空）。
                stage1Age++;
                int colHeight = RBMKDials.getColumnHeight(world);
                int dim = world.provider.getDimension();
                int remaining = Math.max(1, h2Timer);
                for (TileEntityRBMKBase c : cols) {
                    FluidTankNTM st = SteamHelper.steamTank(c);
                    if (st == null || st.getFill() <= 0 || !SteamHelper.isSteamType(st.getTankType())) continue;
                    int fillNow = st.getFill();
                    int drain = Math.max(1, (int) Math.ceil(fillNow / (double) remaining));
                    SteamHelper.drainSteam(c, drain);
                    // 每 3 tick 从通道顶口向上喷一簇白色蒸汽
                    if (stage1Age % 3 == 1) {
                        BlockPos lp = c.getPos().up(colHeight + 1);
                        HbmAdd.NET.sendToAllAround(new PacketJet(
                                        lp.getX() + 0.5D, lp.getY() + 0.7D, lp.getZ() + 0.5D, 2, 1.2F),
                                new TargetPoint(dim, lp.getX() + 0.5D, lp.getY() + 0.5D, lp.getZ() + 0.5D, 96));
                    }
                }

                // 蒸汽爆炸后固定 h2DelayTicks（默认 200 tick = 10 秒）引爆氢爆。
                // 不管顶盖方块有没有放、实体有没有落地，到点必炸。
                h2Timer--;
                if (h2Timer <= 0) {
                    hydrogenExplosion(world);
                }
                return;
            }

            if (stage == 2) {
                // 氢爆把顶盖再次掀飞后，等它最后一次落地回调 onLidImpact(…, 2) 收尾；
                // 没有顶盖实体或实体丢了就等一小会儿自动结束
                doneTimer++;
                if (cap == null || cap.isDead) {
                    if (doneTimer > 80) done = true;
                } else if (doneTimer > 400) {
                    done = true;
                }
            }
        }

        /** 跳起的顶盖区域落地：低音调的金属撞击声（铁砧落地 + 铁活板门合上，低沉铁片砸落感） */
        private void playLidLandingSound(World world, BlockPos lidP, int part) {
            double px = lidP.getX() + 0.5D;
            double pz = lidP.getZ() + 0.5D;
            if (part >= 0 && part <= 3) {
                px += (part & 1) == 0 ? -0.25D : 0.25D;
                pz += ((part >> 1) & 1) == 0 ? -0.25D : 0.25D;
            }
            float p1 = 0.50F + world.rand.nextFloat() * 0.10F;
            float p2 = 0.48F + world.rand.nextFloat() * 0.10F;
            world.playSound(null, px, lidP.getY() + 0.15D, pz,
                    SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.85F, p1);
            world.playSound(null, px, lidP.getY() + 0.15D, pz,
                    SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, 0.55F, p2);
        }

        private void joyJetSound(World world, BlockPos p) {
            HbmAdd.NET.sendToAllAround(new PacketJet(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D, 10, 1.4F),
                    new TargetPoint(world.provider.getDimension(), p.getX(), p.getY(), p.getZ(), 96));
            world.playSound(null, p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D,
                    HBMSoundHandler.rbmkLid, SoundCategory.BLOCKS, 1.6F, 1.0F);
        }

        private void firstExplosion(World world) {
            // 爆炸时动画不结束：继续维持跳动，等氢爆熔毁柱体才停
            for (TileEntityRBMKBase col : cols) {
                writeJumpDamage(col, 1150);
            }
            // 掀盖前先清掉所有跳动覆盖层（发 NaN 让客户端移除 JUMPS 项），
            // 否则烘焙顶盖被摘掉后还会在半空被覆盖层一直画着
            int hh = RBMKDials.getColumnHeight(world);
            for (BlockPos t : lidTiles) {
                com.poser.hbmadd.rbmk.LidJump.clear(t);
                HbmAdd.NET.sendToAllAround(new PacketCoverAnim(t, Double.NaN),
                        new TargetPoint(world.provider.getDimension(), t.getX(), t.getY(), t.getZ(), 96));
            }
            for (BlockPos p : columnPositions) {
                com.poser.hbmadd.rbmk.LidJump.clear(p.up(hh + 1));
                HbmAdd.NET.sendToAllAround(new PacketCoverAnim(p.up(hh + 1), Double.NaN),
                        new TargetPoint(world.provider.getDimension(), p.getX(), p.getY(), p.getZ(), 96));
            }

            double cx = minX + (maxX - minX) / 2.0D + 0.5D;
            double cz = minZ + (maxZ - minZ) / 2.0D + 0.5D;
            int lidY = lidTiles.isEmpty() ? topY + 1 : lidTiles.get(0).getY();

            // 原版爆炸：只要火焰特效，不破坏方块
            world.newExplosion(null, cx, lidY, cz, 6.0F, true, false);

            if (!lidTiles.isEmpty()) {
                // 爆炸时随机删掉一部分通道顶盖，模拟缺失通道顶盖
                List<BlockPos> keepTiles = new ArrayList<>(lidTiles);
                if (keepTiles.size() >= 6) {
                    int removeCount = Math.max(1, (int) Math.round(keepTiles.size() * 0.20D));
                    Collections.shuffle(keepTiles, world.rand);
                    keepTiles = new ArrayList<>(keepTiles.subList(0, Math.max(1, keepTiles.size() - removeCount)));
                }

                // 参考 HBMZZ：把没被删掉的盖板拼成一块整体，偏移按半格（乘 2）存成布局字符串，
                // 随实体生成包一起发给客户端；实体原点就是板子中心。
                // 第三个字段是抬升量（1/16 格）：保留动画里一部分通道顶盖飞起来时的高度差，让顶盖不是纯平面。
                List<int[]> cells = new ArrayList<>();
                for (BlockPos t : keepTiles) {
                    int dx = (int) Math.round((t.getX() - cx) * 2.0D);
                    int dz = (int) Math.round((t.getZ() - cz) * 2.0D);
                    BlockPos colPos = t.down(hh + 1);
                    int seed = seeds.getOrDefault(colPos, world.rand.nextInt(10000));
                    int lift = 0;
                    if ((seed % 100) < 38) {
                        lift = 3 + (seed / 100) % 6; // 3..8 / 16 格 = 0.19~0.5 格
                    }
                    cells.add(new int[]{dx, dz, lift});
                }
                // 飞的时候才变成实体：物理盖板方块从世界里摘掉；烘焙顶盖早就通过 meta 摘掉隐藏了
                for (BlockPos t : lidTiles) {
                    IBlockState st = world.getBlockState(t);
                    if (st.getBlock() instanceof BlockLidPlate) {
                        world.setBlockState(t, Blocks.AIR.getDefaultState(), 2);
                    }
                }
                cap = new EntityRBMKCap(world, cx, lidY, cz, CapLayout.encode(cells));
                // 第一发也别垂直原地落回正中心：随机给一点水平漂移，让它偏着落在堆顶或侧边
                double driftAngle = world.rand.nextDouble() * Math.PI * 2.0D;
                double driftSpeed = 0.075D + world.rand.nextDouble() * 0.035D;
                cap.motionX = Math.cos(driftAngle) * driftSpeed;
                cap.motionZ = Math.sin(driftAngle) * driftSpeed;
                world.spawnEntity(cap);
            }

            // 参考 HBMZZ 的掀盖起爆特效：白闪 + 地面尘环 + 蒸汽柱 + 镜头抖动（不画蘑菇云，别挡住顶盖）
            float blastFxPower = (float) Math.max(10.0D, Config.h2ExplosionPower * 0.8D);
            com.poser.hbmadd.rbmk.RbmkEffects.flash(world, cx, lidY, cz, blastFxPower);
            com.poser.hbmadd.rbmk.RbmkEffects.dustRing(world, cx, lidY, cz,
                    Math.max(8.0D, Config.h2ExplosionPower * 1.8D));
            com.poser.hbmadd.rbmk.RbmkEffects.steam(world, cx, lidY + 0.6D, cz,
                    Math.max(2.0D, (maxX - minX + 1) * 0.5D), 40, 0.42D);
            world.playSound(null, cx, lidY, cz,
                    SoundEvents.ENTITY_ENDERDRAGON_FIREBALL_EPLD, SoundCategory.BLOCKS, 6.0F, 0.6F);
            shake(world, cx, lidY, cz, 9.0F, 220.0F, 60, true);

            clearFire(world, minX, maxX, minZ, maxZ, topY);

            // 蒸汽爆炸的同时：每个柱芯 4 个通道口从柱体底部 +0.5 格向上抽出弯曲通道管
            addBodyPipes(world, columnPositions, hh);

            stage = 1;
            // 蒸汽爆炸 → 氢爆固定间隔（默认 200 tick = 10 秒）
            h2Timer = meltdownToEndTicks(world);
        }

        /**
         * 顶盖落地回调（由 EntityRBMKCap.land() 调用）。
         *
         * <p>参考 HBMZZ 的分段：第一次落地 = 堆芯回应（这里放氢爆 + meltdown），
         * 然后实体自己用 REBLAST_VY 再弹起来；第二次落地 = 小爆炸收尾并永久留在原地。</p>
         */
        public void onLidImpact(EntityRBMKCap lid, int launches) {
            if (lid == null || lid.world == null || lid.world.isRemote) return;
            if (launches <= 1) return; // 氢爆按固定计时器触发，不由落地引爆
            secondImpact(lid.world, lid);
            done = true;
        }

        /** 第二发落地：小一号的爆炸收尾，只扬尘不另开一个大坑 */
        private void secondImpact(World world, EntityRBMKCap lid) {
            float power = (float) Math.max(4.0D, Config.h2ExplosionPower * 0.22D);
            world.createExplosion(null, lid.posX, lid.posY + 0.5D, lid.posZ, power, true);
            // 落地收尾也补一套 HBMZZ 风格的闪光、尘环、蒸汽和抖动
            double ring = 6.0D + power * 0.55D;
            com.poser.hbmadd.rbmk.RbmkEffects.flash(world, lid.posX, lid.posY + 0.5D, lid.posZ, power);
            com.poser.hbmadd.rbmk.RbmkEffects.dustRing(world, lid.posX, lid.posY, lid.posZ, ring);
            com.poser.hbmadd.rbmk.RbmkEffects.steam(world, lid.posX, lid.posY + 0.6D, lid.posZ,
                    Math.min(6.0D, ring * 0.35D), 40, 0.55D);
            shake(world, lid.posX, lid.posY, lid.posZ, Math.min(24.0F, power),
                    48.0F + power * 2.0F, 30, true);
            world.playSound(null, lid.posX, lid.posY, lid.posZ, SoundEvents.ENTITY_GENERIC_EXPLODE,
                    SoundCategory.BLOCKS, 6.0F, 0.62F);
        }

        private void tickCap(World world) {
            if (!capFlying) return;
            capVY -= 0.06D;
            capX += capVX;
            capY += capVY;
            capZ += capVZ;
            capVX *= 0.97D;
            capVZ *= 0.97D;

            double ground = capGround(world) + 0.15D;
            if (capVY < 0.0D && capY <= ground) {
                capY = ground;
                capVY = 0.0D;
                capVX = 0.0D;
                capVZ = 0.0D;
                capFlying = false;
            }
            if ((capSync++ % 2) == 0 || !capFlying) {
                HbmAdd.NET.sendToAllAround(new com.poser.hbmadd.net.PacketCapMaster(
                                capBaseX, capBaseY, capBaseZ, capX, capY, capZ, true),
                        new TargetPoint(world.provider.getDimension(), capX, capY, capZ, 160));
            }
        }

        private double capGround(World world) {
            int fx = (int) Math.floor(capX);
            int fz = (int) Math.floor(capZ);
            for (int y = (int) Math.floor(capY); y >= 0; y--) {
                BlockPos q = new BlockPos(fx, y, fz);
                net.minecraft.block.state.IBlockState st = world.getBlockState(q);
                if (!st.getBlock().isAir(st, world, q) && st.getMaterial().isSolid()) {
                    return y + 1.0D;
                }
            }
            return capBaseY;
        }

        private void clearFire(World world, int minX, int maxX, int minZ, int maxZ, int y) {
            for (int x = minX - 10; x <= maxX + 10; x++) {
                for (int z = minZ - 10; z <= maxZ + 10; z++) {
                    for (int yy = y - 2; yy <= y + 8; yy++) {
                        BlockPos p = new BlockPos(x, yy, z);
                        Block b = world.getBlockState(p).getBlock();
                        if (b == Blocks.FIRE) world.setBlockToAir(p);
                    }
                }
            }
        }

        private void hydrogenExplosion(World world) {
            if (stage >= 2) return; // 顶盖落地回调与兜底计时器只允许引爆一次
            double cx = minX + (maxX - minX) / 2.0D + 0.5D;
            double cz = minZ + (maxZ - minZ) / 2.0D + 0.5D;
            double cy = topY + 1.0D;

            double power = Config.h2ExplosionPower;
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, 12.0F, 0.5F);

            // 氢气爆炸：原版爆炸
            world.createExplosion(null, cx, topY - 2.0D, cz, (float) power, true);

            // 参考 HBMZZ：白闪 + 贴地尘环 + 蒸汽柱 + 镜头/快捷栏抖动，不画蘑菇云
            com.poser.hbmadd.rbmk.RbmkEffects.flash(world, cx, cy, cz, (float) power);
            com.poser.hbmadd.rbmk.RbmkEffects.dustRing(world, cx, topY - 1.0D, cz,
                    Math.max(10.0D, power * 1.8D));
            com.poser.hbmadd.rbmk.RbmkEffects.steam(world, cx, cy + 0.6D, cz,
                    Math.min(8.0D, Math.max(2.0D, (maxX - minX + 1) * 0.6D)), 40, 0.55D);
            shake(world, cx, cy, cz, Math.min(24.0F, (float) power),
                    48.0F + (float) power * 10.0F, 70, true);

            // 柱体按主模组自己的熔毁处理（pribris / corium），不是清成空气
            TileEntityRBMKBase rep = cols.iterator().next();
            if (!rep.isInvalid()) rep.meltdown();

            // 参考 Leafia's Cursed Addon：融毁后的堆芯顶部持续冒黑烟
            // scale = 反应堆半径（9格→4，17格→8），发射器存进存档并周期性同步给附近客户端
            float smokeScale = Math.max(2.0F, ((maxX - minX) + (maxZ - minZ)) / 4.0F);
            addReactorSmoke(world, cx, cy, cz, smokeScale);

            // 氢爆后堆芯开口上方出现蓝色电离辐射光柱，持续 5 分钟
            addBlueBeam(world, cx, cy + 0.2D, cz, BLUE_BEAM_TICKS);

            clearFire(world, minX, maxX, minZ, maxZ, topY);

            // 氢爆把顶盖再掀一次（参考 HBMZZ：第一次落地被堆芯顶回去；
            // 这里改成固定 200 tick 的氢爆把它顶回去），之后最后一次落地收尾
            if (cap != null && !cap.isDead) {
                cap.hydrogenKick();
            }

            stage = 2;
            doneTimer = 0;
        }
    }
}
