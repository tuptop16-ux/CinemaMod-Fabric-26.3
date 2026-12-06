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
    private static final int PANEL_WIDTH = 260;
    private static final int INNER_WIDTH = 228;
    private static final int ROW_STEP = 24;
    private static final int PANEL_HEIGHT = 212;

    private boolean shouldReloadScreen;

    public VideoSettingsScreen() {
        super(Component.translatable("gui.cinemamod.settings.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        VideoSettings settings = CinemaModClient.getInstance().getVideoSettings();
        int x = panelLeft() + (PANEL_WIDTH - INNER_WIDTH) / 2;
        int y = topY();

        addRenderableWidget(new AbstractSliderButton(
                x, y, INNER_WIDTH, 20,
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
        y += ROW_STEP;

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.ambient_enabled"), mc.font)
                        .pos(x, y)
                        .selected(settings.isAmbientEnabled())
                        .onValueChange((checkbox, checked) -> settings.setAmbientEnabled(checked))
                        .build()
        );
        y += ROW_STEP;

        addRenderableWidget(new AbstractSliderButton(
                x, y, INNER_WIDTH, 20,
                ambientIntensityLabel(settings.getAmbientIntensity()),
                settings.getAmbientIntensity()
        ) {
            @Override
            protected void updateMessage() {
                setMessage(ambientIntensityLabel((float) this.value));
            }

            @Override
            protected void applyValue() {
                settings.setAmbientIntensity((float) this.value);
            }
        });
        y += ROW_STEP;

        double spreadNorm = Math.max(0.0, Math.min(1.0, (settings.getAmbientSpread() - 0.15f) / 0.85f));
        addRenderableWidget(new AbstractSliderButton(
                x, y, INNER_WIDTH, 20,
                ambientSpreadLabel(settings.getAmbientSpread()),
                spreadNorm
        ) {
            @Override
            protected void updateMessage() {
                setMessage(ambientSpreadLabel(sliderToSpread(this.value)));
            }

            @Override
            protected void applyValue() {
                settings.setAmbientSpread(sliderToSpread(this.value));
            }
        });
        y += ROW_STEP;

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.ambient_sidebars"), mc.font)
                        .pos(x, y)
                        .selected(settings.isAmbientSidebars())
                        .onValueChange((checkbox, checked) -> settings.setAmbientSidebars(checked))
                        .build()
        );
        y += ROW_STEP;

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.mute_alt_tab"), mc.font)
                        .pos(x, y)
                        .selected(settings.isMuteWhenAltTabbed())
                        .onValueChange((checkbox, checked) -> settings.setMuteWhenAltTabbed(checked))
                        .build()
        );
        y += ROW_STEP;

        addRenderableWidget(
                Checkbox.builder(Component.translatable("gui.cinemamod.settings.hide_crosshair"), mc.font)
                        .pos(x, y)
                        .selected(settings.isHideCrosshair())
                        .onValueChange((checkbox, checked) -> settings.setHideCrosshair(checked))
                        .build()
        );
        y += ROW_STEP;

        int gap = 6;
        int halfWidth = (INNER_WIDTH - gap) / 2;
        addRenderableWidget(Button.builder(
                        Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()),
                        button -> {
                            settings.setNextBrowserResolution();
                            button.setMessage(Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()));
                            shouldReloadScreen = true;
                        }
                ).bounds(x, y, halfWidth, 20).build()
        );

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()),
                        button -> {
                            settings.setNextBrowserRefreshRate();
                            button.setMessage(Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()));
                            shouldReloadScreen = true;
                        }
                ).bounds(x + halfWidth + gap, y, INNER_WIDTH - halfWidth - gap, 20).build()
        );
    }

    private static float sliderToSpread(double sliderValue) {
        return 0.15f + (float) Math.max(0.0, Math.min(1.0, sliderValue)) * 0.85f;
    }

    private static Component volumeLabel(float vol) {
        return Component.translatable("gui.cinemamod.settings.volume", Math.round(vol * 100f));
    }

    private static Component ambientIntensityLabel(float intensity) {
        return Component.translatable("gui.cinemamod.settings.ambient_intensity", Math.round(intensity * 100f));
    }

    private static Component ambientSpreadLabel(float spread) {
        return Component.translatable("gui.cinemamod.settings.ambient_spread", Math.round(spread * 100f));
    }

    private int panelLeft() {
        return (this.width - PANEL_WIDTH) / 2;
    }

    private int topY() {
        return Math.max(28, (this.height - 216) / 2);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int panelX = panelLeft();
        int panelY = topY() - 12;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL_BACKGROUND, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int titleY = Math.max(6, topY() - 24);
        graphics.centeredText(Minecraft.getInstance().font, this.title, this.width / 2, titleY, 0xFFFFFFFF);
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
