package com.poser.hbmadd.event;

import com.hbm.inventory.fluid.tank.FluidTankNTM;
import com.hbm.tileentity.machine.rbmk.RBMKDials;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase;
import com.poser.hbmadd.Config;
import com.poser.hbmadd.show.ShowManager;
import com.poser.hbmadd.util.SteamHelper;

import com.hbm.blocks.machine.rbmk.RBMKBase;
import com.hbm.handler.radiation.ChunkRadiationManager;
import com.poser.hbmadd.block.BlockLidPlate;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.GameRules;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;

public class WorldHandler {

    /** 注册本模组的 gamerule：/gamerule startToMeltdown <秒> 和 /gamerule meltdownToEnd <秒> */
    public static void ensureGameRules(World world) {
        if (world == null || world.isRemote) return;
        try {
            GameRules rules = world.getGameRules();
            if (!rules.hasRule("startToMeltdown")) {
                rules.addGameRule("startToMeltdown", "20", GameRules.ValueType.NUMERICAL_VALUE);
            }
            if (!rules.hasRule("meltdownToEnd")) {
                rules.addGameRule("meltdownToEnd", "10", GameRules.ValueType.NUMERICAL_VALUE);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public void onWorldLoad(net.minecraftforge.event.world.WorldEvent.Load event) {
        if (event.getWorld() == null || event.getWorld().isRemote) return;
        ensureGameRules(event.getWorld());
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        World world = event.world;
        if (world.isRemote) return;

        if (world.getTotalWorldTime() % 20 == 0) {
            ensureGameRules(world);
            repairColumns(world);
            // 演出中（包括掀盖后的等待阶段）不要补盖板：掀飞的方块已经清成空气
            if (!ShowManager.isShowRunning(world)) ensureLidBlocks(world);
        }
        // 每个 tick 都把原版盖的 meta 摘成无盖（12），原版顶盖模型永远不会显示；
        // 自定义整块顶盖统一由客户端 CoverRenderer 在柱芯上方 core+height+1 绘制。
        stripVanillaLids(world);
        ShowManager.tick(world);

        if (world.getTotalWorldTime() % 20 != 0) return;
        if (Config.enablePositiveFeedback) positiveFeedback(world);
    }

    /**
     * 给每个还在的 RBMK 真柱芯顶上补一块“实体顶盖方块”（hbmadd:rbmk_lid_plate，show=true）。
     *
     * <p>外观还是由客户端 CoverRenderer 画（show=true 时方块模型不可见），
     * 这一块方块只负责提供<b>整个 1×1×1 方块的碰撞体积</b>：
     * 平时就是完整一格；演出动画里顶盖向上跳、再落回去时，BlockLidPlate 的碰撞盒子
     * 会跟着 LidJump 的偏移上下移动；顶盖被掀飞、方块被清成空气后就没有碰撞体积了。</p>
     */
    private void ensureLidBlocks(World world) {
        BlockLidPlate lid = com.poser.hbmadd.HbmAdd.LID_PLATE;
        if (lid == null) return;
        int height = RBMKDials.getColumnHeight(world);
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            if (!(te instanceof TileEntityRBMKBase)) continue;
            BlockPos core = te.getPos();
            IBlockState st = world.getBlockState(core);
            if (!(st.getBlock() instanceof RBMKBase)) continue;
            if (st.getBlock().getMetaFromState(st) < 12) continue; // 只认真柱芯
            BlockPos lidPos = core.up(height + 1);
            if (!world.isBlockLoaded(lidPos)) continue;
            IBlockState ls = world.getBlockState(lidPos);
            if (ls.getBlock().isAir(ls, world, lidPos)) {
                world.setBlockState(lidPos, lid.getDefaultState().withProperty(BlockLidPlate.SHOW, true), 2);
            }
        }
    }

    /**
     * 1.3.1 的旧 bug：在虚拟柱体方块上调用 world.getTileEntity() 会在那一格
     * 新建一个空白的柱体方块实体（World.getTileEntity 是 IMMEDIATE 创建）。
     * 结果就是一根柱子上多出好几个空白 TE，点盖板打开的是一根"没燃料"的空棒。
     * 这里每 20 tick 把虚拟柱体上（meta < 12）的多余 TE 清掉；真柱芯（meta >= 12）不动。
     */
    private void repairColumns(World world) {
        int height = RBMKDials.getColumnHeight(world);
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            if (!(te instanceof TileEntityRBMKBase)) continue;
            BlockPos pos = te.getPos();
            IBlockState st = world.getBlockState(pos);
            boolean dummy = !(st.getBlock() instanceof RBMKBase)
                    || st.getBlock().getMetaFromState(st) < 12;
            if (dummy) {
                te.invalidate();
                world.removeTileEntity(pos);
            }
        }
        // 被旧版放到半空里的盖板（下方 height+1 格不是真柱芯）也清掉
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            if (!(te instanceof com.poser.hbmadd.tile.TileEntityLidPlate)) continue;
            BlockPos pos = te.getPos();
            BlockPos core = pos.down(height + 1);
            IBlockState cs = world.getBlockState(core);
            boolean onColumn = cs.getBlock() instanceof RBMKBase
                    && cs.getBlock().getMetaFromState(cs) >= 12;
            if (!onColumn) {
                world.setBlockState(pos, net.minecraft.init.Blocks.AIR.getDefaultState(), 2);
            }
        }
    }

    /**
     * 通过方块的 meta 链找真正的柱芯（BlockDummyable.findCore），
     * 绝不调用 world.getTileEntity 去"摸"虚拟柱体格。
     */
    public static BlockPos findRealCore(World world, BlockPos pos) {
        if (pos == null) return null;
        if (!world.isBlockLoaded(pos)) return null;
        IBlockState st = world.getBlockState(pos);
        if (!(st.getBlock() instanceof RBMKBase)) return null;
        int meta = st.getBlock().getMetaFromState(st);
        if (meta < 12) {
            if (st.getBlock() instanceof com.hbm.blocks.BlockDummyable) {
                BlockPos core = ((com.hbm.blocks.BlockDummyable) st.getBlock()).findCore(world, pos);
                if (core != null) return core;
            }
            return null;
        }
        return pos;
    }

    /**
     * 把柱芯的顶盖 meta 改成"无盖"（12）。
     *
     * <p>坑：Forge 1.12 的 TileEntity.shouldRefresh 对模组 TE（isVanilla=false）是
     * "只要新旧 IBlockState 不是同一个对象就刷新"，Chunk.setBlockState 就会
     * world.removeTileEntity(pos) —— 直接把燃料棒 TE 连燃料一起删掉！
     * HBM 的 RBMK TE 没把 isVanilla 设成 true，所以直接 setBlockState(core, ...)
     * 会"一盖上去燃料就没了"。这里在改状态的那一瞬间用反射把 TE 的
     * isVanilla 临时置 true（shouldRefresh 就只比较方块类型，同方块改 meta 不会
     * 删 TE），改完马上改回 false。反射失败就宁可不改，绝不删 TE。</p>
     */
    public static boolean clearLidSafely(World world, BlockPos core) {
        return setMetaSafely(world, core, 12);
    }

    /**
     * 安全修改 RBMK 柱芯的 meta（12 无盖 / 13 玻璃盖 / 15 标准盖），不让 Forge 删掉 TE。
     * 反射失败返回 false，调用方应放弃修改。
     */
    public static boolean setMetaSafely(World world, BlockPos core, int targetMeta) {
        IBlockState st = world.getBlockState(core);
        if (!(st.getBlock() instanceof RBMKBase)) return false;
        int meta = st.getBlock().getMetaFromState(st);
        if (meta == targetMeta) return true;
        TileEntity te = world.getTileEntity(core);
        if (te == null) return false;
        try {
            java.lang.reflect.Field f = TileEntity.class.getDeclaredField("isVanilla");
            f.setAccessible(true);
            boolean old = f.getBoolean(te);
            f.setBoolean(te, true);
            try {
                world.setBlockState(core, st.withProperty(RBMKBase.META, Integer.valueOf(targetMeta)), 2);
            } finally {
                f.setBoolean(te, old);
            }
            return true;
        } catch (Throwable t) {
            // 反射不可用：宁可不改，也绝不把燃料棒 TE 删掉
            return false;
        }
    }

    /**
     * 所有通道默认都是"不带盖板"的：把主模组自带的盖板从方块上摘掉（meta 12 = 无盖），
     * 没插我们那块 hbmadd:rbmk_lid_plate 的通道就一路漏辐射。
     */
    private void stripVanillaLids(World world) {
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            if (!(te instanceof TileEntityRBMKBase)) continue;
            BlockPos core = te.getPos();
            IBlockState st = world.getBlockState(core);
            if (!(st.getBlock() instanceof RBMKBase)) continue;
            int meta = st.getBlock().getMetaFromState(st);
            if (meta < 12) continue; // 虚拟柱体
            if (RBMKBase.metaToLid(meta) > 0) {
                // 原版顶盖模型（meta 13/15）一律摘掉隐藏；摘盖前反射保护 TE，燃料不会丢
                clearLidSafely(world, core);
            }
        }
    }

    /**
     * 顶盖显示已经改成客户端渲染层统一绘制（自定义整块顶盖永远在柱芯上方），
     * 右键柱体不再放物理盖板方块，直接放行给 HBM 原版逻辑打开反应堆 GUI。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        // 手持 HBM 的“RBMK 控制台连接装置”右击自定义顶盖方块时，顶盖本体不是 RBMKBase，
        // 原版 ItemRBMKTool 会因为判定不到 RBMK 方块而记录不了坐标；
        // 这里把顶盖也纳入判定：往下找到真正的 RBMK 柱芯，按原版同样的 NBT 和提示完成记录。
        ItemStack held = event.getItemStack();
        if (held != null && !held.isEmpty()
                && held.getItem() == com.hbm.items.ModItems.rbmk_tool) {
            World world = event.getWorld();
            BlockPos clicked = event.getPos();
            IBlockState clickedState = world.getBlockState(clicked);
            if (clickedState.getBlock() instanceof BlockLidPlate) {
                int height = RBMKDials.getColumnHeight(world);
                BlockPos core = findRealCore(world, clicked.down(height + 1));
                if (core == null) {
                    for (int i = 1; i <= height + 2; i++) {
                        core = findRealCore(world, clicked.down(i));
                        if (core != null) break;
                    }
                }
                if (core != null) {
                    if (!world.isRemote) {
                        if (!held.hasTagCompound()) held.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
                        net.minecraft.nbt.NBTTagCompound tag = held.getTagCompound();
                        tag.setInteger("posX", core.getX());
                        tag.setInteger("posY", core.getY());
                        tag.setInteger("posZ", core.getZ());
                        event.getEntityPlayer().sendMessage(new net.minecraft.util.text.TextComponentTranslation(
                                held.getUnlocalizedName() + ".linked")
                                .setStyle(new net.minecraft.util.text.Style()
                                        .setColor(net.minecraft.util.text.TextFormatting.YELLOW)));
                    }
                    event.setCanceled(true);
                    event.setCancellationResult(net.minecraft.util.EnumActionResult.SUCCESS);
                    return;
                }
            }
        }
        // 不取消事件，让原版 RBMKBase.openInv 正常工作
    }

    /** 蒸汽越多，产生越快：正反馈 */
    private void positiveFeedback(World world) {
        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList)) {
            FluidTankNTM tank = SteamHelper.steamTank(te);
            if (tank == null) continue;
            int max = tank.getMaxFill();
            int fill = tank.getFill();
            if (max <= 0 || fill <= max * 0.4D) continue;

            double ratio = fill / (double) max;
            int extra = (int) Math.ceil(max * Config.feedbackRate * ratio * ratio);
            if (extra <= 0) continue;

            tank.setFill(Math.min(max, fill + extra));
            if (te instanceof TileEntityRBMKBase) {
                TileEntityRBMKBase base = (TileEntityRBMKBase) te;
                base.heat = Math.max(100.0D, base.heat - extra * 0.02D);
            }
            te.markDirty();
        }
    }
}
