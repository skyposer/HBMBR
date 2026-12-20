package com.poser.hbmadd.client;

import com.poser.hbmadd.HbmAdd;
import com.poser.hbmadd.net.PacketBuildRBMK;

import net.minecraft.client.gui.GuiScreen;
import java.io.IOException;

/** RBMKbuild 选择菜单：选择 9 格或 17 格测试反应堆示例。 */
public class GuiRBMKBuilder extends GuiScreen {

    private final int baseX, baseY, baseZ;
    private int card1X, card1Y, card2Y;

    public GuiRBMKBuilder(int x, int y, int z) {
        this.baseX = x;
        this.baseY = y;
        this.baseZ = z;
    }

    private int panelLeft() {
        return this.width / 2 - 210;
    }

    private int panelTop() {
        return this.height / 2 - 136;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        int left = panelLeft();
        int top = panelTop();
        int right = left + 420;
        int bottom = top + 236;
        // 主面板
        drawRect(left, top, right, bottom, 0xD0101824);
        drawRect(left, top, right, top + 1, 0xFF4A6A88);
        drawRect(left, bottom - 1, right, bottom, 0xFF4A6A88);
        drawRect(left, top, left + 1, bottom, 0xFF4A6A88);
        drawRect(right - 1, top, right, bottom, 0xFF4A6A88);

        drawCenteredString(this.fontRenderer, "RBMKbuild · 选择测试反应堆", this.width / 2, top + 18, 0xEAF3FC);
        drawCenteredString(this.fontRenderer, "选择后会在刚才点击的位置生成对应尺寸的调试结构", this.width / 2, top + 38, 0x8FA9C2);

        card1X = left + 20;
        card1Y = top + 64;
        card2Y = card1Y + 78;
        boolean h1 = isInside(mouseX, mouseY, card1X, card1Y, 380, 66);
        boolean h2 = isInside(mouseX, mouseY, card1X, card2Y, 380, 66);

        drawCard(card1X, card1Y, h1, "示例 1 · 直径 9 格 · 69 根",
                "反射24 · 控制24 · 蒸汽12 · HEAus 8 · Pu238Be 1");
        drawCard(card1X, card2Y, h2, "示例 2 · 直径 17 格 · 225 根",
                "反射48 · 控制24 · 蒸汽144 · HEAus 8 · Pu238Be 1");

        drawCenteredString(this.fontRenderer, "ESC 关闭", this.width / 2, top + 214, 0x6E8298);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawCard(int x, int y, boolean hover, String title, String desc) {
        int bg = hover ? 0xFF1E3348 : 0xE8192635;
        int border = hover ? 0xFF7FB8E8 : 0xFF3B556E;
        drawRect(x, y, x + 380, y + 66, bg);
        drawRect(x, y, x + 380, y + 1, border);
        drawRect(x, y + 65, x + 380, y + 66, border);
        drawRect(x, y, x + 1, y + 66, border);
        drawRect(x + 379, y, x + 380, y + 66, border);
        drawString(this.fontRenderer, title, x + 16, y + 13, hover ? 0xFFFFFF : 0xE2EEF9);
        drawString(this.fontRenderer, desc, x + 16, y + 36, hover ? 0xB9D6EE : 0x8CA4BC);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton == 0) {
            if (isInside(mouseX, mouseY, card1X, card1Y, 380, 66)) {
                HbmAdd.NET.sendToServer(new PacketBuildRBMK(baseX, baseY, baseZ, 0));
                this.mc.displayGuiScreen(null);
                return;
            }
            if (isInside(mouseX, mouseY, card1X, card2Y, 380, 66)) {
                HbmAdd.NET.sendToServer(new PacketBuildRBMK(baseX, baseY, baseZ, 1));
                this.mc.displayGuiScreen(null);
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
