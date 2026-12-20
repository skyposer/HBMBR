package com.poser.hbmadd.block;

import com.hbm.blocks.machine.rbmk.RBMKBase;
import com.hbm.tileentity.machine.rbmk.RBMKDials;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 真正的盖板方块：1x1，厚 0.25，放在柱体顶上那一格里。
 * 有盖板就点它开原来的 UI；没盖板就直接右键柱体把这块板放上去。
 */
public class BlockLidPlate extends Block {

    /** 板子本体只占这一格下面 0.25 */
    /** true = 演出中：方块本身不画模型，改由 BER 按跳动高度画 */
    public static final PropertyBool SHOW = PropertyBool.create("show");

    private static final AxisAlignedBB AABB = new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);

    public BlockLidPlate() {
        super(Material.IRON);
        this.setHardness(1.0F);
        this.setResistance(30.0F);
        this.setLightOpacity(0);
        this.setCreativeTab(net.minecraft.creativetab.CreativeTabs.BUILDING_BLOCKS);
        this.setDefaultState(this.blockState.getBaseState().withProperty(SHOW, false));
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return boxAt(world, pos);
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return boxAt(world, pos);
    }

    /**
     * 整个 1×1×1 方块都是碰撞体积。
     * 动画播放（顶盖向上跳起、再落回去）时，整个碰撞盒子跟着 LidJump 里的跳动偏移上下平移；
     * 顶盖被掀飞成实体后方块已经被清成空气，这里也就不再被调用 —— 没有碰撞体积。
     */
    private static AxisAlignedBB boxAt(IBlockAccess world, BlockPos pos) {
        double lift = 0.0D;
        if (world instanceof World) {
            lift = com.poser.hbmadd.rbmk.LidJump.get(pos);
        }
        return lift == 0.0D ? AABB : AABB.offset(0.0D, lift, 0.0D);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, new IProperty[]{SHOW});
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(SHOW) ? 1 : 0;
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(SHOW, meta == 1);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Override
    public net.minecraft.tileentity.TileEntity createTileEntity(net.minecraft.world.World world, IBlockState state) {
        return new com.poser.hbmadd.tile.TileEntityLidPlate();
    }

    /**
     * 平时用普通的方块模型（blockstates 里的 show=false -> rbmk_lid_plate.json），
     * 只有演出跳动时（show=true -> 空模型）才交给 CoverRenderer 按跳动高度画。
     */
    @Override
    public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return state.getValue(SHOW)
                ? net.minecraft.util.EnumBlockRenderType.INVISIBLE
                : net.minecraft.util.EnumBlockRenderType.MODEL;
    }

    /** 贴图带透明通道：走 cutout 渲染层，透明像素直接挖空 */
    @Override
    public net.minecraft.util.BlockRenderLayer getBlockLayer() {
        return com.poser.hbmadd.Config.lidTranslucent
                ? net.minecraft.util.BlockRenderLayer.TRANSLUCENT
                : net.minecraft.util.BlockRenderLayer.CUTOUT_MIPPED;
    }

    @Override
    public boolean canRenderInLayer(IBlockState state, net.minecraft.util.BlockRenderLayer layer) {
        return layer == getBlockLayer() || layer == net.minecraft.util.BlockRenderLayer.SOLID;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isSideSolid(IBlockState base_state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        return base_state.getValue(SHOW) ? side == EnumFacing.DOWN : true;
    }

    /** 点盖板 = 点它下面那根柱体，交给原版方块开 UI（只找真柱芯，不摸虚拟柱体） */
    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing facing, float hitX, float hitY, float hitZ) {
        int height = RBMKDials.getColumnHeight(world);
        for (int i = 1; i <= height + 2; i++) {
            BlockPos below = pos.down(i);
            BlockPos core = com.poser.hbmadd.event.WorldHandler.findRealCore(world, below);
            if (core == null) continue;
            IBlockState cs = world.getBlockState(core);
            if (!(cs.getBlock() instanceof RBMKBase)) continue;
            if (!(world.getTileEntity(core) instanceof com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase)) continue;
            return cs.getBlock().onBlockActivated(world, core, cs, player, hand, facing, hitX, hitY, hitZ);
        }
        return false;
    }
}
