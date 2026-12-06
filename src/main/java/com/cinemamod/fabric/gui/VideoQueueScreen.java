package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.gui.widget.VideoQueueWidget;
import com.cinemamod.fabric.util.NetworkUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class VideoQueueScreen extends Screen {

    private static final Identifier PANEL_BACKGROUND = Identifier.withDefaultNamespace("social_interactions/background");
    protected static KeyMapping keyBinding;

    public VideoQueueWidget videoQueueWidget;

    public VideoQueueScreen() {
        super(Component.translatable("gui.cinemamod.queue.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        int panelX = panelLeft() + 3;
        int listY = 72;
        int listHeight = Math.max(48, panelBodyRows() * 16 - 8);
        videoQueueWidget = new VideoQueueWidget(this, mc, panelX + 6, listY, 224, listHeight, 19);
        addRenderableWidget(videoQueueWidget);

        Button videoSettingsButton = Button.builder(
                        Component.translatable("gui.cinemamod.settings.title"),
                        button -> mc.gui.setScreen(new VideoSettingsScreen())
                )
                .bounds(panelLeft() + 23, panelBodyHeight() + 78, 196, 20)
                .build();
        addRenderableWidget(videoSettingsButton);
    }

    private int panelBodyHeight() {
        return Math.max(52, this.height - 128 - 16);
    }

    private int panelBodyRows() {
        return this.panelBodyHeight() / 16;
    }

    private int listBottom() {
        return 80 + this.panelBodyRows() * 16 - 8;
    }

    private int panelLeft() {
        return (this.width - 238) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int panelX = panelLeft() + 3;
        int panelH = this.panelBodyRows() * 16 + 16;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL_BACKGROUND, panelX, 64, 236, panelH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Minecraft mc = Minecraft.getInstance();
        Component header = Component.translatable("gui.cinemamod.queue.header", videoQueueWidget.children().size());
        graphics.centeredText(mc.font, header, this.width / 2, 54, 0xFFFFFFFF);
        if (videoQueueWidget.children().isEmpty()) {
            graphics.centeredText(mc.font, Component.translatable("gui.cinemamod.queue.empty"), this.width / 2, (56 + listBottom()) / 2, 0xFFCCCCCC);
        } else if (videoQueueWidget.scrollAmount() == 0.0) {
            graphics.centeredText(mc.font, Component.translatable("gui.cinemamod.queue.up_next"), -158 + this.width / 2, 76, 0xFFFFFFFF);
        }
    }

    @Override
    public void onClose() {
        super.onClose();
        NetworkUtil.sendShowVideoTimelinePacket();
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (keyBinding != null && keyBinding.matches(event)) {
            onClose();
            return true;
        }
        return super.keyReleased(event);
    }

    public static void registerKeyInput() {
        keyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.openvideoqueue",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_R,
                CinemaModClient.KEYBIND_CATEGORY
        ));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (!CinemaModClient.getInstance().getScreenManager().hasActiveScreen()) {
                return;
            }
            if (keyBinding.consumeClick()) {
                client.gui.setScreen(new VideoQueueScreen());
            }
        });
    }

}
