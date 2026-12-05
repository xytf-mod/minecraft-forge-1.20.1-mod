package com.example.examplemod.client;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.block.ArtifactForgeBlockEntity;
import com.example.examplemod.menu.ArtifactForgeMenu;
import com.example.examplemod.network.ForgeUpgradePacket;
import com.example.examplemod.network.ModNetwork;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 神器锻造台界面：左侧为锻造区，右侧为“一键升级”面板。
 */
public class ArtifactForgeScreen extends AbstractContainerScreen<ArtifactForgeMenu> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("examplemod", "textures/gui/artifact_forge.png");

    /** 右侧面板内容区的左边缘与水平中心（相对 GUI 左上角）。 */
    private static final int PANEL_LEFT = 179;
    private static final int PANEL_CENTER = 207;
    private static final int STEP_MINUS_X = 192;
    private static final int STEP_PLUS_X = 218;
    private static final int TIER_ROW_Y = 30;
    private static final int LEVEL_ROW_Y = 48;
    private static final int UPGRADE_BUTTON_Y = 96;
    private static final int UPGRADE_BUTTON_W = 56;
    private static final int UPGRADE_BUTTON_H = 15;

    private int targetTier;
    private int targetLevel;
    private int shownTier = -1;
    private int shownLevel = -1;

    public ArtifactForgeScreen(ArtifactForgeMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 240;
        this.imageHeight = 166;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        syncSelection();
        // 贴图实际尺寸为 240×166，必须显式指定，否则默认按 256×256 采样会拉伸并截断
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 240, 166);
        // 标题下方的高亮线按锻造台等级着色
        int accent = switch (menu.getForgeLevel()) {
            case 2 -> 0xFF6FA8C8;
            case 3 -> 0xFF9C6AD8;
            default -> 0xFFC97A2A;
        };
        graphics.fill(leftPos + 8, topPos + 21, leftPos + 168, topPos + 23, accent);
        renderAutoPanel(graphics, mouseX, mouseY);
    }

    /** 右侧一键升级面板：阶/级选择、材料需求与升级按钮。 */
    private void renderAutoPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        int panelX = leftPos + PANEL_LEFT;
        graphics.drawCenteredString(font,
                Component.translatable("gui.examplemod.forge.auto.title").getString(),
                leftPos + PANEL_CENTER, topPos + 7, 0xFFE8C87A);

        if (!menu.hasArtifact()) {
            graphics.drawCenteredString(font,
                    Component.translatable("gui.examplemod.forge.auto.empty").getString(),
                    leftPos + PANEL_CENTER, topPos + 70, 0xFF8A8A98);
            return;
        }

        drawStepper(graphics, mouseX, mouseY, TIER_ROW_Y,
                Component.translatable("gui.examplemod.forge.auto.tier").getString(),
                targetTier, targetTier > menu.getArtifactTier(), targetTier < maxTier());
        drawStepper(graphics, mouseX, mouseY, LEVEL_ROW_Y,
                Component.translatable("gui.examplemod.forge.auto.level").getString(),
                targetLevel, targetLevel > menu.getArtifactLevel(), targetLevel < maxLevel());

        graphics.fill(panelX, topPos + 63, leftPos + 235, topPos + 64, 0xFF20202A);

        int shardCost = shardCost();
        int sandCost = sandCost();
        drawCost(graphics, 68, Component.translatable("gui.examplemod.forge.auto.cost_shard", shardCost),
                countItem(ExampleMod.TIME_SHARD.get()) >= shardCost);
        drawCost(graphics, 81, Component.translatable("gui.examplemod.forge.auto.cost_sand", sandCost),
                countItem(ExampleMod.TIME_SAND.get()) >= sandCost);

        boolean changed = targetTier > menu.getArtifactTier() || targetLevel > menu.getArtifactLevel();
        drawButton(graphics, mouseX, mouseY, leftPos + PANEL_LEFT, topPos + UPGRADE_BUTTON_Y,
                UPGRADE_BUTTON_W, UPGRADE_BUTTON_H,
                Component.translatable("gui.examplemod.forge.auto.button").getString(), changed);

        graphics.drawString(font,
                Component.translatable("gui.examplemod.forge.auto.target", targetTier, targetLevel).getString(),
                panelX, topPos + 120, 0xFFD8D8E0, false);
        graphics.drawString(font,
                Component.translatable("gui.examplemod.forge.auto.seconds",
                        TimeRewindManager.BASE_SECONDS + targetLevel - 1).getString(),
                panelX, topPos + 132, 0xFF9FE0C0, false);
    }

    private void drawStepper(GuiGraphics graphics, int mouseX, int mouseY, int rowY,
            String label, int value, boolean minusActive, boolean plusActive) {
        int panelX = leftPos + PANEL_LEFT;
        graphics.drawString(font, label, panelX + 1, topPos + rowY + 2, 0xFFD8D8E0, false);
        drawSmallButton(graphics, mouseX, mouseY, panelX + 13, topPos + rowY, "-", minusActive);
        graphics.drawCenteredString(font, String.valueOf(value),
                leftPos + PANEL_CENTER + 1, topPos + rowY + 2, 0xFFFFD479);
        drawSmallButton(graphics, mouseX, mouseY, leftPos + STEP_PLUS_X, topPos + rowY, "+", plusActive);
    }

    private void drawSmallButton(GuiGraphics graphics, int mouseX, int mouseY, int x, int y,
            String label, boolean active) {
        drawButton(graphics, mouseX, mouseY, x, y, 12, 12, label, active);
    }

    private void drawButton(GuiGraphics graphics, int mouseX, int mouseY, int x, int y,
            int width, int height, String label, boolean active) {
        boolean hover = active && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        int border = active ? (hover ? 0xFF8C8CA0 : 0xFF6A6A7C) : 0xFF3A3A46;
        int fill = active ? (hover ? 0xFF4C4C5E : 0xFF34343F) : 0xFF262630;
        int textColor = active ? (hover ? 0xFFFFFFFF : 0xFFE0E0E8) : 0xFF6E6E7A;
        graphics.fill(x, y, x + width, y + height, border);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
        graphics.drawCenteredString(font, label, x + width / 2, y + (height - 8) / 2, textColor);
    }

    private void drawCost(GuiGraphics graphics, int y, Component text, boolean enough) {
        graphics.drawString(font, text.getString(), leftPos + PANEL_LEFT, topPos + y,
                enough ? 0xFF9FE0A0 : 0xFFE08A8A, false);
    }

    /** 当前品质允许的最高位格：破损 3 阶、普通 6 阶、高阶 9 阶。 */
    private int maxTier() {
        return Math.max(menu.getArtifactTier(),
                TimeRewindManager.maxTierForQuality(menu.getArtifactQuality()));
    }

    /** 目标级数上限：该阶位允许的最大强化级数。 */
    private int maxLevel() {
        return TimeRewindManager.maxUpgrades(targetTier) + 1;
    }

    /** 目标级数下限：升阶时必须先把当前阶位强化到满级。 */
    private int minLevel() {
        int currentLevel = menu.getArtifactLevel();
        if (targetTier > menu.getArtifactTier()) {
            return Math.max(currentLevel, TimeRewindManager.maxUpgrades(targetTier - 1) + 1);
        }
        return currentLevel;
    }

    private int shardCost() {
        int cost = 0;
        for (int tier = menu.getArtifactTier(); tier < targetTier; tier++) {
            cost += tier;
        }
        return cost;
    }

    private int sandCost() {
        return (targetLevel - menu.getArtifactLevel()) * 8;
    }

    private int countItem(Item item) {
        Player player = this.minecraft.player;
        if (player == null) {
            return 0;
        }
        int amount = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        return amount;
    }

    /** 神器被替换或升级后，把选择重置到当前阶/级。 */
    private void syncSelection() {
        int tier = menu.getArtifactTier();
        int level = menu.getArtifactLevel();
        if (tier != shownTier || level != shownLevel) {
            shownTier = tier;
            shownLevel = level;
            targetTier = tier;
            targetLevel = level;
        }
        targetTier = Mth.clamp(targetTier, tier, maxTier());
        targetLevel = Mth.clamp(targetLevel, minLevel(), maxLevel());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && menu.hasArtifact()) {
            if (inside(mouseX, mouseY, STEP_MINUS_X, TIER_ROW_Y, 12, 12)) {
                targetTier = Math.max(menu.getArtifactTier(), targetTier - 1);
                targetLevel = Math.min(targetLevel, maxLevel());
                return true;
            }
            if (inside(mouseX, mouseY, STEP_PLUS_X, TIER_ROW_Y, 12, 12)) {
                targetTier = Math.min(maxTier(), targetTier + 1);
                return true;
            }
            if (inside(mouseX, mouseY, STEP_MINUS_X, LEVEL_ROW_Y, 12, 12)) {
                targetLevel = Math.max(menu.getArtifactLevel(), targetLevel - 1);
                return true;
            }
            if (inside(mouseX, mouseY, STEP_PLUS_X, LEVEL_ROW_Y, 12, 12)) {
                targetLevel = Math.min(maxLevel(), targetLevel + 1);
                return true;
            }
            if (inside(mouseX, mouseY, PANEL_LEFT, UPGRADE_BUTTON_Y,
                    UPGRADE_BUTTON_W, UPGRADE_BUTTON_H)) {
                if (targetTier > menu.getArtifactTier() || targetLevel > menu.getArtifactLevel()) {
                    ModNetwork.CHANNEL.sendToServer(
                            new ForgeUpgradePacket(menu.getForgePos(), targetTier, targetLevel));
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean inside(double mouseX, double mouseY, int relX, int relY, int width, int height) {
        return mouseX >= leftPos + relX && mouseX < leftPos + relX + width
                && mouseY >= topPos + relY && mouseY < topPos + relY + height;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // 悬停产物槽时显示详细原因
        if (this.hoveredSlot != null && this.hoveredSlot.index == ArtifactForgeBlockEntity.RESULT_SLOT) {
            graphics.renderTooltip(font, menu.getStatusMessage(), mouseX, mouseY);
        }
        // 悬停右侧按钮时显示按钮说明
        if (isHoveringAutoButton(mouseX, mouseY)) {
            graphics.renderTooltip(font,
                    Component.translatable("gui.examplemod.forge.auto.tip"), mouseX, mouseY);
        }
    }

    private boolean isHoveringAutoButton(int mouseX, int mouseY) {
        if (!menu.hasArtifact()) {
            return false;
        }
        return inside(mouseX, mouseY, STEP_MINUS_X, TIER_ROW_Y, 12, 12)
                || inside(mouseX, mouseY, STEP_PLUS_X, TIER_ROW_Y, 12, 12)
                || inside(mouseX, mouseY, STEP_MINUS_X, LEVEL_ROW_Y, 12, 12)
                || inside(mouseX, mouseY, STEP_PLUS_X, LEVEL_ROW_Y, 12, 12)
                || inside(mouseX, mouseY, PANEL_LEFT, UPGRADE_BUTTON_Y, UPGRADE_BUTTON_W, UPGRADE_BUTTON_H);
    }
}
