package com.example.examplemod.client;

import com.example.examplemod.menu.ArtifactForgeMenu;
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
    }
}
