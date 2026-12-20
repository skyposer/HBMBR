package com.poser.hbmadd.item;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

/** 调试工具：Shift + 右键 方块，读出那个面的贴图（sprite 名）。 */
public class ItemRBMKProbe extends Item {

    public ItemRBMKProbe() {
        this.setMaxStackSize(1);
        this.setCreativeTab(CreativeTabs.TOOLS);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);

        if (!player.isSneaking()) {
            player.sendMessage(new TextComponentString(TextFormatting.YELLOW
                    + "[hbmadd] 按住 Shift 再右键方块，才能读出那个面的贴图"));
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
        try {
            Class<?> probe = Class.forName("com.poser.hbmadd.client.BlockProbe");
            probe.getMethod("probe", EntityPlayer.class).invoke(null, player);
        } catch (Throwable ignored) {
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }
}
