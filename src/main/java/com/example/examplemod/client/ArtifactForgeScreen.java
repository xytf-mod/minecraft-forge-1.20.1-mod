package com.example.examplemod.client;

import com.example.examplemod.menu.ArtifactForgeMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * 神器锻造台界面渲染。
 */
public class ArtifactForgeScreen extends AbstractContainerScreen<ArtifactForgeMenu> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("examplemod", "textures/gui/artifact_forge.png");

    public ArtifactForgeScreen(ArtifactForgeMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // 贴图实际尺寸为 176×166，必须显式指定，否则默认按 256×256 采样会拉伸并截断
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 176, 166);
        // 标题下方的高亮线按锻造台等级着色
        int accent = switch (menu.getForgeLevel()) {
            case 2 -> 0xFF6FA8C8;
            case 3 -> 0xFF9C6AD8;
            default -> 0xFFC97A2A;
        };
        graphics.fill(leftPos + 8, topPos + 21, leftPos + 168, topPos + 23, accent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // 右上角显示当前锻造状态
        int status = menu.getForgeStatus();
        String key = switch (status) {
            case 1 -> "gui.examplemod.forge.level";
            case 2 -> "gui.examplemod.forge.materials";
            case 3 -> "gui.examplemod.forge.ready";
            default -> "gui.examplemod.forge.no_artifact";
        };
        ChatFormatting color = status == 3 ? ChatFormatting.GREEN
                : status == 1 ? ChatFormatting.RED : ChatFormatting.GRAY;
        Component text = Component.translatable(key).withStyle(color);
        graphics.drawString(font, text,
                leftPos + imageWidth - 8 - font.width(text), topPos + 6, 0xFFFFFF, false);
    }
}
