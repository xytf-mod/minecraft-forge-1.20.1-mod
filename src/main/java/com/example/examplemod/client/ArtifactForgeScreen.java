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
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight);
    }
}
