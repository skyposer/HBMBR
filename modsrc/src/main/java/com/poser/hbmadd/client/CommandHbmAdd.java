package com.poser.hbmadd.client;

import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import java.util.ArrayList;
import java.util.List;

/** 客户端命令：/hbmadd info | off x y z | uv u v | uvscale s | reset | probe */
public class CommandHbmAdd extends CommandBase {

    @Override
    public String getName() {
        return "hbmadd";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/hbmadd info|probe|off <x> <y> <z>|uv <u> <v>|uvscale <s>|reset";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return true;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Minecraft mc = Minecraft.getMinecraft();
        if (args.length == 0) {
            send(TextFormatting.YELLOW + getUsage(sender));
            return;
        }
        String sub = args[0].toLowerCase();

        if (sub.equals("info")) {
            send(TextFormatting.AQUA + "覆盖层参数: " + TuneState.describe());
            send(TextFormatting.GRAY + "（用 /hbmadd probe 对准方块看它的贴图名）");
        } else if (sub.equals("probe")) {
            BlockProbe.probe(mc.player);
        } else if (sub.equals("reset")) {
            TuneState.reset();
            send(TextFormatting.GREEN + "已重置: " + TuneState.describe());
        } else if (sub.equals("off") && args.length >= 4) {
            TuneState.offX = parse(args[1]);
            TuneState.offY = parse(args[2]);
            TuneState.offZ = parse(args[3]);
            send(TextFormatting.GREEN + "偏移已设置: " + TuneState.describe());
        } else if (sub.equals("uv") && args.length >= 3) {
            TuneState.uvU = parse(args[1]);
            TuneState.uvV = parse(args[2]);
            send(TextFormatting.GREEN + "UV 偏移已设置: " + TuneState.describe());
        } else if (sub.equals("uvscale") && args.length >= 2) {
            TuneState.uvScale = parse(args[1]);
            send(TextFormatting.GREEN + "UV 缩放已设置: " + TuneState.describe());
        } else {
            send(TextFormatting.RED + getUsage(sender));
        }
    }

    private double parse(String s) throws CommandException {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            throw new CommandException("不是数字: " + s);
        }
    }

    private void send(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) mc.player.sendMessage(new TextComponentString(text));
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
                                          net.minecraft.util.math.BlockPos targetPos) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.add("info");
            out.add("probe");
            out.add("off");
            out.add("uv");
            out.add("uvscale");
            out.add("reset");
        }
        return out;
    }
}
