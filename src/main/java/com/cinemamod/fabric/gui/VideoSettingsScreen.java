package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.util.UpdateChecker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Unified 2-column CinemaMod Settings Screen combining:
 * - Audio, Ambient Light & 9:16 Sidebar Blur
 * - Range/Chunk auto-stop distance
 * - Subtitles (CC), Resolution, Refresh Rate, Browser Language
 * - Hardware Acceleration (restart), AdGuard DNS (restart), Update Check
 * - Customizable UI Theme & Color editor link
 */
public class VideoSettingsScreen extends Screen {

    private static final int ROW_STEP = 24;

    @Nullable
    private final Screen parent;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private boolean shouldReloadScreen;

    public VideoSettingsScreen() {
        this(null);
    }

    public VideoSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.cinemamod.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient.getVideoSettings();

        panelW = Math.min(440, this.width - 20);
        int rows = 9;
        panelH = Math.min(34 + rows * ROW_STEP + 10, this.height - 16);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int pad = 12;
        int fullW = panelW - pad * 2;
        int gap = 8;
        int halfW = (fullW - gap) / 2;
        int leftX = panelX + pad;
        int rightX = leftX + halfW + gap;
        int y = panelY + 32;

        // Row 1: Cinema Volume slider (full width)
        addRenderableWidget(new CinemaVolumeSlider(leftX, y, fullW, 20));
        y += ROW_STEP;

        // Row 2: Ambient Light | Vertical Video Sidebar Blur
        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.settings.ambient_enabled", settings.isAmbientEnabled()),
                btn -> {
                    settings.setAmbientEnabled(!settings.isAmbientEnabled());
                    btn.setMessage(toggleLabel("gui.cinemamod.settings.ambient_enabled", settings.isAmbientEnabled()));
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.settings.ambient_sidebars", settings.isAmbientSidebars()),
                btn -> {
                    settings.setAmbientSidebars(!settings.isAmbientSidebars());
                    btn.setMessage(toggleLabel("gui.cinemamod.settings.ambient_sidebars", settings.isAmbientSidebars()));
                }
        ).bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 3: Ambient Intensity | Ambient Spread sliders
        addRenderableWidget(new AbstractSliderButton(
                leftX, y, halfW, 20,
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

        double spreadNorm = Math.max(0.0, Math.min(1.0, (settings.getAmbientSpread() - 0.15f) / 0.85f));
        addRenderableWidget(new AbstractSliderButton(
                rightX, y, halfW, 20,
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

        // Row 4: Subtitles (CC) | Mute Alt-Tab
        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.v2.cc", settings.isSubtitlesEnabled()),
                btn -> {
                    boolean next = !settings.isSubtitlesEnabled();
                    settings.setSubtitlesEnabled(next);
                    modClient.getScreenManager().applySubtitlesToAll(next);
                    btn.setMessage(toggleLabel("gui.cinemamod.v2.cc", next));
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.settings.mute_alt_tab", settings.isMuteWhenAltTabbed()),
                btn -> {
                    settings.setMuteWhenAltTabbed(!settings.isMuteWhenAltTabbed());
                    btn.setMessage(toggleLabel("gui.cinemamod.settings.mute_alt_tab", settings.isMuteWhenAltTabbed()));
                }
        ).bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 5: Hide Crosshair | Audio Range Auto-Stop Distance
        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.settings.hide_crosshair", settings.isHideCrosshair()),
                btn -> {
                    settings.setHideCrosshair(!settings.isHideCrosshair());
                    btn.setMessage(toggleLabel("gui.cinemamod.settings.hide_crosshair", settings.isHideCrosshair()));
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                audioDistanceLabel(settings.getMaxAudioDistance()),
                btn -> {
                    settings.setNextMaxAudioDistance();
                    btn.setMessage(audioDistanceLabel(settings.getMaxAudioDistance()));
                }
        ).tooltip(Tooltip.create(Component.translatable("gui.cinemamod.settings.audio_distance.hint")))
                .bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 6: Resolution | Refresh Rate
        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()),
                btn -> {
                    settings.setNextBrowserResolution();
                    btn.setMessage(Component.translatable("gui.cinemamod.settings.resolution", settings.getBrowserResolution()));
                    shouldReloadScreen = true;
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()),
                btn -> {
                    settings.setNextBrowserRefreshRate();
                    btn.setMessage(Component.translatable("gui.cinemamod.settings.refresh_rate", settings.getBrowserRefreshRate()));
                    shouldReloadScreen = true;
                }
        ).bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 7: Hardware Acceleration (restart) | AdGuard DNS (restart)
        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.v2.settings.hwaccel", settings.isHardwareAcceleration()),
                btn -> {
                    settings.setHardwareAcceleration(!settings.isHardwareAcceleration());
                    btn.setMessage(toggleLabel("gui.cinemamod.v2.settings.hwaccel", settings.isHardwareAcceleration()));
                }
        ).tooltip(Tooltip.create(Component.translatable("gui.cinemamod.v2.settings.hwaccel.hint")))
                .bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.v2.settings.adguard", settings.isAdguardDns()),
                btn -> {
                    settings.setAdguardDns(!settings.isAdguardDns());
                    btn.setMessage(toggleLabel("gui.cinemamod.v2.settings.adguard", settings.isAdguardDns()));
                }
        ).tooltip(Tooltip.create(Component.translatable("gui.cinemamod.v2.settings.adguard.hint")))
                .bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 8: Browser Language | Update Check Toggle
        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.v2.settings.browserlang_val", settings.getBrowserLanguage()),
                btn -> {
                    settings.setNextBrowserLanguage();
                    btn.setMessage(Component.translatable("gui.cinemamod.v2.settings.browserlang_val", settings.getBrowserLanguage()));
                }
        ).tooltip(Tooltip.create(Component.translatable("gui.cinemamod.v2.settings.browserlang.hint")))
                .bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.settings.check_updates", settings.isCheckUpdates()),
                btn -> {
                    settings.setCheckUpdates(!settings.isCheckUpdates());
                    btn.setMessage(toggleLabel("gui.cinemamod.settings.check_updates", settings.isCheckUpdates()));
                }
        ).bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP;

        // Row 9: UI Theme & Colors Editor | Done
        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.ui.open_editor"),
                btn -> mc.gui.setScreen(new UiThemeSettingsScreen(this))
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.close"),
                btn -> onClose()
        ).bounds(rightX, y, halfW, 20).build());

        // Optional update button in header if a new release is detected
        if (UpdateChecker.isUpdateAvailable() && settings.isCheckUpdates()) {
            addRenderableWidget(Button.builder(
                    Component.translatable("gui.cinemamod.update.badge", UpdateChecker.getLatestVersion()),
                    btn -> UpdateChecker.openReleasePage()
            ).bounds(panelX + panelW - pad - 94, panelY + 4, 94, 18).build());
        }
    }

    private static Component toggleLabel(String key, boolean enabled) {
        return Component.literal(Component.translatable(key).getString() + ": " + (enabled ? "ON" : "OFF"));
    }

    private static Component audioDistanceLabel(int dist) {
        if (dist <= 0) {
            return Component.translatable("gui.cinemamod.settings.audio_distance_chunk");
        }
        return Component.translatable("gui.cinemamod.settings.audio_distance", dist);
    }

    private static float sliderToSpread(double sliderValue) {
        return 0.15f + (float) Math.max(0.0, Math.min(1.0, sliderValue)) * 0.85f;
    }

    private static Component ambientIntensityLabel(float intensity) {
        return Component.translatable("gui.cinemamod.settings.ambient_intensity", Math.round(intensity * 100f));
    }

    private static Component ambientSpreadLabel(float spread) {
        return Component.translatable("gui.cinemamod.settings.ambient_spread", Math.round(spread * 100f));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        UiTheme.drawBorderedBox(graphics, panelX, panelY, panelW, panelH, UiTheme.panelBg(), UiTheme.border());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 26, UiTheme.headerBg());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 2, UiTheme.accent());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.text(Minecraft.getInstance().font, this.title, panelX + 12, panelY + 9, UiTheme.textPrimary(), false);
    }

    @Override
    public void onClose() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        modClient.getVideoSettings().saveAsync();
        if (shouldReloadScreen) {
            modClient.getScreenManager().reloadAll();
        }
        Minecraft mc = Minecraft.getInstance();
        if (parent != null) {
            mc.gui.setScreen(parent);
        } else {
            super.onClose();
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
