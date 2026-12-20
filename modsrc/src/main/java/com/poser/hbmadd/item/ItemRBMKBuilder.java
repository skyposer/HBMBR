package com.poser.hbmadd.item;

import com.hbm.blocks.ModBlocks;
import com.poser.hbmadd.HbmAdd;
import com.poser.hbmadd.net.PacketOpenBuilderMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import com.hbm.blocks.machine.rbmk.RBMKBase;
import com.hbm.handler.MultiblockHandlerXR;
import com.hbm.items.ModItems;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import java.lang.reflect.Field;

/** 调试工具 RBMKbuild：右键打开菜单，选择 9 格或 17 格近似圆 RBMK 测试反应堆示例。 */
public class ItemRBMKBuilder extends Item {

    public static final double RADIUS_SQ_9 = 20.25D;
    public static final double RADIUS_SQ_17 = 72.25D;

    public ItemRBMKBuilder() {
        this.setMaxStackSize(1);
        this.setCreativeTab(CreativeTabs.TOOLS);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hitX, float hitY, float hitZ) {
        if (!world.isRemote && player instanceof EntityPlayerMP) {
            BlockPos base = pos.offset(facing);
            HbmAdd.NET.sendTo(new PacketOpenBuilderMenu(base.getX(), base.getY(), base.getZ()),
                    (EntityPlayerMP) player);
        }
        return EnumActionResult.SUCCESS;
    }

    /** 菜单选择后由服务端调用：mode 0 = 9 格示例，mode 1 = 17 格示例。 */
    public static void buildFromMenu(EntityPlayer player, World world, BlockPos base, int mode) {
        if (world.isRemote) return;
        int m = mode == 1 ? 1 : 0;
        double radiusSq = m == 1 ? RADIUS_SQ_17 : RADIUS_SQ_9;
        int[] counts = buildReactor(world, base, radiusSq);
        String size = m == 1 ? "17 格" : "9 格";
        String index = m == 1 ? "2/2" : "1/2";
        player.sendMessage(new TextComponentString(TextFormatting.GREEN
                + "[hbmadd] 已生成 " + size + "直径调试 RBMK（示例 " + index + "）：反射层 " + counts[0]
                + " 根，控制棒 " + counts[1] + " 根，蒸汽通道 " + counts[2]
                + " 个，燃料通道 " + counts[3] + " 根（8 根 HEAus + 中心 Pu238Be 中子源）"));
    }

    private static int[] buildReactor(World world, BlockPos base, double radiusSq) {
        int extent = (int) Math.floor(Math.sqrt(radiusSq));
        // 先清出整座反应堆所需的竖直空间，避免残留方块卡住多方块结构
        for (int dx = -extent; dx <= extent; dx++) {
            for (int dz = -extent; dz <= extent; dz++) {
                if (!inside(dx, dz, radiusSq)) continue;
                BlockPos c = base.add(dx, 0, dz);
                for (int dy = 0; dy <= 6; dy++) {
                    BlockPos p = c.up(dy);
                    if (!world.isAirBlock(p)) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), 2);
                    }
                }
            }
        }

        int[] counts = new int[4]; // 0 反射层, 1 控制棒, 2 蒸汽通道, 3 燃料/中子源通道
        // 17 格示例按 9 格布局整体放大 2 倍（中心十字/四角燃料坐标 ×2）
        int layoutScale = radiusSq > 50.0D ? 2 : 1;
        for (int dx = -extent; dx <= extent; dx++) {
            for (int dz = -extent; dz <= extent; dz++) {
                if (!inside(dx, dz, radiusSq)) continue;

                boolean center = dx == 0 && dz == 0;
                boolean edge = isEdge(dx, dz, radiusSq);
                Block block;
                if (edge) {
                    // 外圈：反射层
                    block = ModBlocks.rbmk_reflector;
                    counts[0]++;
                } else if (isFuelPos(dx, dz, layoutScale)) {
                    // 中心 + 十字距 2×scale 格 + 四个角 (±2×scale,±2×scale)：燃料通道
                    block = ModBlocks.rbmk_rod;
                    counts[3]++;
                } else if (isControlPos(dx, dz, layoutScale)) {
                    // 十字距 1×/3×scale 格 + 四角燃料向四周各延伸 1 格：控制棒
                    block = ModBlocks.rbmk_control;
                    counts[1]++;
                } else {
                    // 其余内部位置：蒸汽通道
                    block = ModBlocks.rbmk_boiler;
                    counts[2]++;
                }

                BlockPos core = base.add(dx, 0, dz);
                IBlockState coreState = block.getDefaultState().withProperty(RBMKBase.META, 12);
                world.setBlockState(core, coreState, 3);

                RBMKBase rbmk = (RBMKBase) block;
                int height = rbmk.getDimensions(world)[0];
                MultiblockHandlerXR.fillSpace(world, core.getX(), core.getY(), core.getZ(),
                        rbmk.getDimensions(world), block, EnumFacing.NORTH);
                rbmk.makeExtra(world, core.getX(), core.getY() + height, core.getZ());

                TileEntity te = world.getTileEntity(core);
                if (te != null) {
                    String cn = te.getClass().getName();
                    try {
                        if (cn.endsWith("TileEntityRBMKRod")) {
                            IItemHandler inv = te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
                            if (inv != null) {
                                // 边上的 8 个燃料通道放 HEAus；中心放钚238-铍中子源（Pu238Be）
                                ItemStack fuel = center ? new ItemStack(ModItems.rbmk_fuel_pu238be)
                                        : new ItemStack(ModItems.rbmk_fuel_heaus);
                                inv.insertItem(0, fuel, false);
                            }
                            te.markDirty();
                        } else if (cn.endsWith("TileEntityRBMKBoiler")) {
                            Object feed = findFieldValue(te, "feed");
                            if (feed != null) {
                                Object max = feed.getClass().getMethod("getMaxFill").invoke(feed);
                                feed.getClass().getMethod("setFill", int.class).invoke(feed, max);
                            }
                            te.markDirty();
                        } else if (cn.endsWith("TileEntityRBMKControlManual")) {
                            setFieldDouble(te, "level", 0.0D);
                            setFieldDouble(te, "targetLevel", 0.0D);
                            te.markDirty();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return counts;
    }

    private static Object findFieldValue(Object obj, String name) throws Exception {
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static void setFieldDouble(Object obj, String name, double value) throws Exception {
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(obj, value);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
    }

    private static boolean isCornerFuel(int dx, int dz, int scale) {
        return Math.abs(dx) == 2 * scale && Math.abs(dz) == 2 * scale;
    }

    private static boolean isFuelPos(int dx, int dz, int scale) {
        if (dx == 0 && dz == 0) return true;
        if (isCornerFuel(dx, dz, scale)) return true;
        return (Math.abs(dx) == 2 * scale && dz == 0) || (dx == 0 && Math.abs(dz) == 2 * scale);
    }

    private static boolean isControlPos(int dx, int dz, int scale) {
        // 中心向四方向：距 1×scale 与 3×scale 格
        int d1 = scale;
        int d3 = 3 * scale;
        if ((Math.abs(dx) == d1 || Math.abs(dx) == d3) && dz == 0) return true;
        if (dx == 0 && (Math.abs(dz) == d1 || Math.abs(dz) == d3)) return true;
        // 四个角燃料 (±2×scale, ±2×scale) 的上下左右四个相邻格
        int c = 2 * scale;
        for (int cx = -c; cx <= c; cx += 2 * c) {
            for (int cz = -c; cz <= c; cz += 2 * c) {
                if (Math.abs(dx - cx) + Math.abs(dz - cz) == 1) return true;
            }
        }
        return false;
    }

    private static boolean isEdge(int dx, int dz, double radiusSq) {
        return !inside(dx + 1, dz, radiusSq) || !inside(dx - 1, dz, radiusSq)
                || !inside(dx, dz + 1, radiusSq) || !inside(dx, dz - 1, radiusSq);
    }

    private static boolean inside(int dx, int dz, double radiusSq) {
        return dx * dx + dz * dz <= radiusSq;
    }
}
