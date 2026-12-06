package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class VideoSettingsScreen extends Screen {

    private static final Identifier PANEL_BACKGROUND = Identifier.withDefaultNamespace("social_interactions/background");
    private boolean shouldReloadScreen;

    public VideoSettingsScreen() {
        super(Component.translatable("gui.cinemamod.settings.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        VideoSettings settings = CinemaModClient.getInstance().getVideoSettings();
        int x = panelLeft() + 23;

        addRenderableWidget(new AbstractSliderButton(
                x, 78, 196, 20,
                volumeLabel(settings.getVolume()),
                settings.getVolume()
        ) {
            @Override
            protected void updateMessage() {
                setMessage(volumeLabel((float) this.value));
            }

            @Override
            protected void applyValue() {
                float vol = (float) this.value;
                for (com.cinemamod.fabric.screen.Screen screen : CinemaModClient.getInstance().getScreenManager().getScreens()) {
                    if (!screen.isMuted()) {
                        screen.setVideoVolume(vol);
                    }
                }
                settings.setVolume(vol);
            }
        });

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.mute_alt_tab"), mc.font)
                        .pos(x, 110)
                        .selected(settings.isMuteWhenAltTabbed())
                        .onValueChange((checkbox, checked) -> settings.setMuteWhenAltTabbed(checked))
                        .build()
        );

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.hide_crosshair"), mc.font)
                        .pos(x, 142)
                        .selected(settings.isHideCrosshair())
                        .onValueChange((checkbox, checked) -> settings.setHideCrosshair(checked))
                        .build()
        );

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()),
                        button -> {
                            settings.setNextBrowserResolution();
                            button.setMessage(Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()));
                            shouldReloadScreen = true;
                        }
                ).bounds(x, 174, 196, 20).build()
        );

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()),
                        button -> {
                            settings.setNextBrowserRefreshRate();
                            button.setMessage(Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()));
                            shouldReloadScreen = true;
                        }
                ).bounds(x, 206, 196, 20).build()
        );
    }

    private static Component volumeLabel(float vol) {
        return Component.translatable("gui.cinemamod.settings.volume", Math.round(vol * 100f));
    }

    private int panelBodyHeight() {
        return Math.max(52, this.height - 128 - 16);
    }

    private int panelBodyRows() {
        return this.panelBodyHeight() / 16;
    }

    private int panelLeft() {
        return (this.width - 238) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int panelX = panelLeft() + 3;
        int panelH = Math.max(184, this.panelBodyRows() * 16 + 16);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL_BACKGROUND, panelX, 64, 236, panelH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(Minecraft.getInstance().font, this.title, this.width / 2, 54, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        super.onClose();
        CinemaModClient.getInstance().getVideoSettings().saveAsync();
        if (shouldReloadScreen) {
            for (com.cinemamod.fabric.screen.Screen screen : CinemaModClient.getInstance().getScreenManager().getScreens()) {
                if (screen.hasBrowser()) {
                    screen.reload();
                }
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (Minecraft.getInstance().options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

}
