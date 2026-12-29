package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.modern.ModernButton;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.gui.modern.ModernSlider;
import com.cinemamod.fabric.gui.modern.ModernToggle;
import com.cinemamod.fabric.util.UpdateChecker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Modern glassmorphism 2-column CinemaMod Settings Screen.
 * Zero vanilla stone widgets — all controls use Pretendard font and adaptive theme colors.
 */
public class VideoSettingsScreen extends Screen {

    private static final int ROW_H = 21;
    private static final int ROW_GAP = 4;

    @Nullable
    private final Screen parent;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int headerH = 30;
    private boolean shouldReloadScreen;
    private ModernSlider volumeSlider;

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

        panelW = Math.max(200, Math.min(460, this.width - 16));
        panelH = Math.max(180, Math.min(346, this.height - 10));
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int pad = 12;
        int fullW = panelW - pad * 2;
        int gap = 8;
        int halfW = (fullW - gap) / 2;
        int leftX = panelX + pad;
        int rightX = leftX + halfW + gap;
        int y = panelY + headerH + 8;

        // Header close + optional update badge
        addRenderableWidget(new ModernButton(panelX + panelW - pad - 22, panelY + 5, 22, 20, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        if (UpdateChecker.isUpdateAvailable() && settings.isCheckUpdates()) {
            Component upd = Component.translatable("gui.cinemamod.update.badge", UpdateChecker.getLatestVersion());
            int uw = UiTheme.width(mc.font, upd) + 14;
            addRenderableWidget(new ModernButton(panelX + panelW - pad - 26 - uw, panelY + 5, uw, 20, upd,
                    b -> {
                        if (UpdateChecker.canAutoUpdate()) {
                            UpdateChecker.startAutoUpdate();
                        } else {
                            UpdateChecker.openReleasePage();
                        }
                    })
                    .variant(ModernButton.Variant.ACCENT));
        }

        // Row 1: Cinema Volume slider (full width)
        volumeSlider = addRenderableWidget(new ModernSlider(
                leftX, y, fullW, 26,
                Component.translatable("gui.cinemamod.settings.volume_label"),
                settings.getVolume(),
                v -> Math.round(v * 100f) + "%",
                v -> {
                    float vol = (float) v;
                    settings.setVolume(vol);
                    if (volumeSlider != null) {
                        volumeSlider.icon(vol <= 0.005f ? ModernIcons.Icon.MUTE : ModernIcons.Icon.VOLUME);
                    }
                    if (modClient.getScreenManager() != null) {
                        modClient.getScreenManager().applyVolumeToAll();
                    }
                }
        ).icon(settings.getVolume() <= 0.005f ? ModernIcons.Icon.MUTE : ModernIcons.Icon.VOLUME)
                .onRelease(settings::saveAsync));
        y += 32;

        // Row 2: Ambient Light | Vertical Sidebar Blur
        addRenderableWidget(new ModernToggle(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.ambient_enabled"),
                settings.isAmbientEnabled(),
                settings::setAmbientEnabled));

        addRenderableWidget(new ModernToggle(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.ambient_sidebars"),
                settings.isAmbientSidebars(),
                settings::setAmbientSidebars));
        y += ROW_H + ROW_GAP;

        // Row 3: Ambient Intensity | Ambient Spread sliders
        addRenderableWidget(new ModernSlider(
                leftX, y, halfW, 26,
                Component.translatable("gui.cinemamod.settings.ambient_intensity_label"),
                settings.getAmbientIntensity(),
                v -> Math.round(v * 100f) + "%",
                v -> settings.setAmbientIntensity((float) v)
        ).onRelease(settings::saveAsync));

        float spreadSpan = Math.max(0.01f, VideoSettings.MAX_AMBIENT_SPREAD - VideoSettings.MIN_AMBIENT_SPREAD);
        double spreadNorm = Math.max(0.0, Math.min(1.0, (settings.getAmbientSpread() - VideoSettings.MIN_AMBIENT_SPREAD) / spreadSpan));
        addRenderableWidget(new ModernSlider(
                rightX, y, halfW, 26,
                Component.translatable("gui.cinemamod.settings.ambient_spread_label"),
                spreadNorm,
                v -> Math.round(sliderToSpread(v) * 100f) + "%",
                v -> settings.setAmbientSpread(sliderToSpread(v))
        ).onRelease(settings::saveAsync));
        y += 32;

        // Row 4: Subtitles (CC) | Mute Alt-Tab
        addRenderableWidget(new ModernToggle(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.v2.cc"),
                settings.isSubtitlesEnabled(),
                val -> {
                    settings.setSubtitlesEnabled(val);
                    modClient.getScreenManager().applySubtitlesToAll(val);
                }));

        addRenderableWidget(new ModernToggle(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.mute_alt_tab"),
                settings.isMuteWhenAltTabbed(),
                settings::setMuteWhenAltTabbed));
        y += ROW_H + ROW_GAP;

        // Row 5: Hide Crosshair | Auto-stop distance
        addRenderableWidget(new ModernToggle(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.hide_crosshair"),
                settings.isHideCrosshair(),
                settings::setHideCrosshair));

        addRenderableWidget(new ModernButton(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.audio_distance_label"),
                btn -> {
                    settings.setNextMaxAudioDistance();
                    btn.setBadgeText(audioDistanceBadge(settings.getMaxAudioDistance()));
                })
                .badge(audioDistanceBadge(settings.getMaxAudioDistance()))
                .tooltip(Component.translatable("gui.cinemamod.settings.audio_distance.hint")));
        y += ROW_H + ROW_GAP;

        // Row 6: Resolution | Refresh Rate
        addRenderableWidget(new ModernButton(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.resolution_label"),
                btn -> {
                    settings.setNextBrowserResolution();
                    btn.setBadgeText(settings.getBrowserResolution() + "p");
                    shouldReloadScreen = true;
                })
                .badge(settings.getBrowserResolution() + "p"));

        addRenderableWidget(new ModernButton(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.refresh_rate_label"),
                btn -> {
                    settings.setNextBrowserRefreshRate();
                    btn.setBadgeText(settings.getBrowserRefreshRate() + "fps");
                    shouldReloadScreen = true;
                })
                .badge(settings.getBrowserRefreshRate() + "fps"));
        y += ROW_H + ROW_GAP;

        // Row 7: Hardware Acceleration | AdGuard DNS
        addRenderableWidget(new ModernToggle(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.v2.settings.hwaccel"),
                settings.isHardwareAcceleration(),
                settings::setHardwareAcceleration)
                .tooltip(Component.translatable("gui.cinemamod.v2.settings.hwaccel.hint")));

        addRenderableWidget(new ModernToggle(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.v2.settings.adguard"),
                settings.isAdguardDns(),
                settings::setAdguardDns)
                .tooltip(Component.translatable("gui.cinemamod.v2.settings.adguard.hint")));
        y += ROW_H + ROW_GAP;

        // Row 8: Browser Language | Update Check
        addRenderableWidget(new ModernButton(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.v2.settings.browserlang_label"),
                btn -> {
                    settings.setNextBrowserLanguage();
                    btn.setBadgeText(settings.getBrowserLanguage());
                })
                .badge(settings.getBrowserLanguage())
                .tooltip(Component.translatable("gui.cinemamod.v2.settings.browserlang.hint")));

        addRenderableWidget(new ModernToggle(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.check_updates"),
                settings.isCheckUpdates(),
                settings::setCheckUpdates));
        y += ROW_H + ROW_GAP;

        // Row 9: Background Playback | Unfocused Audio Mode
        addRenderableWidget(new ModernToggle(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.background_playback"),
                settings.isBackgroundPlayback(),
                val -> {
                    settings.setBackgroundPlayback(val);
                    if (modClient.getScreenManager() != null) {
                        modClient.getScreenManager().applyVolumeToAll();
                    }
                }));

        addRenderableWidget(new ModernButton(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.unfocused_audio_mode"),
                btn -> {
                    String next = nextMode(VideoSettings.UNFOCUSED_AUDIO_MODES, settings.getUnfocusedAudioMode());
                    settings.setUnfocusedAudioMode(next);
                    btn.setBadgeText(unfocusedAudioBadge(next));
                    if (modClient.getScreenManager() != null) {
                        modClient.getScreenManager().applyVolumeToAll();
                    }
                })
                .badge(unfocusedAudioBadge(settings.getUnfocusedAudioMode())));
        y += ROW_H + ROW_GAP;

        // Row 10: Out-of-Range Mode | Distance Audio Attenuation
        addRenderableWidget(new ModernButton(leftX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.out_of_range_mode"),
                btn -> {
                    String next = nextMode(VideoSettings.OUT_OF_RANGE_MODES, settings.getOutOfRangeMode());
                    settings.setOutOfRangeMode(next);
                    btn.setBadgeText(outOfRangeBadge(next));
                    if (modClient.getScreenManager() != null) {
                        modClient.getScreenManager().applyVolumeToAll();
                    }
                })
                .badge(outOfRangeBadge(settings.getOutOfRangeMode())));

        addRenderableWidget(new ModernToggle(rightX, y, halfW, ROW_H,
                Component.translatable("gui.cinemamod.settings.distance_attenuation"),
                settings.isDistanceAudioAttenuation(),
                val -> {
                    settings.setDistanceAudioAttenuation(val);
                    if (modClient.getScreenManager() != null) {
                        modClient.getScreenManager().applyVolumeToAll();
                    }
                }));
        y += ROW_H + ROW_GAP + 4;

        // Bottom row: Customize UI | Done
        addRenderableWidget(new ModernButton(leftX, y, halfW, 24,
                Component.translatable("gui.cinemamod.ui.open_editor"),
                btn -> mc.gui.setScreen(new UiThemeSettingsScreen(this)))
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.PALETTE, 9));

        addRenderableWidget(new ModernButton(rightX, y, halfW, 24,
                Component.translatable("gui.cinemamod.close"),
                btn -> onClose())
                .variant(ModernButton.Variant.ACCENT)
                .bold(true));
    }

    private static String audioDistanceBadge(int dist) {
        if (dist <= 0) {
            return Component.translatable("gui.cinemamod.settings.audio_distance_chunk_short").getString();
        }
        return dist + "m";
    }

    private static String nextMode(String[] modes, String current) {
        if (modes == null || modes.length == 0) {
            return current;
        }
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equalsIgnoreCase(current)) {
                return modes[(i + 1) % modes.length];
            }
        }
        return modes[0];
    }

    private static String unfocusedAudioBadge(String mode) {
        String key = "gui.cinemamod.settings.unfocused_mode." + (mode != null ? mode.toLowerCase() : "duck");
        return Component.translatable(key).getString();
    }

    private static String outOfRangeBadge(String mode) {
        String key = "gui.cinemamod.settings.out_of_range." + (mode != null ? mode.toLowerCase() : "mute_keep");
        return Component.translatable(key).getString();
    }

    private static float sliderToSpread(double sliderValue) {
        float span = VideoSettings.MAX_AMBIENT_SPREAD - VideoSettings.MIN_AMBIENT_SPREAD;
        return VideoSettings.MIN_AMBIENT_SPREAD + (float) Math.max(0.0, Math.min(1.0, sliderValue)) * span;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        UiTheme.drawGlassPanel(graphics, panelX, panelY, panelW, panelH);
        UiTheme.drawHeaderStrip(graphics, panelX, panelY, panelW, headerH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Font font = Minecraft.getInstance().font;
        UiTheme.drawRoundedRect(graphics, panelX + 12, panelY + 11, 7, 7, 3, UiTheme.accent());
        UiTheme.drawBoldText(graphics, font, this.title, panelX + 24, panelY + UiTheme.textOffsetY(headerH), UiTheme.textPrimary());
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
