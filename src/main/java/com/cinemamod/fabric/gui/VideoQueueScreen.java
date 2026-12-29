package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.modern.ModernButton;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.gui.modern.ModernSlider;
import com.cinemamod.fabric.gui.widget.VideoQueueWidget;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.util.OwnedVideoTracker;
import com.cinemamod.fabric.util.UpdateChecker;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Modern glassmorphism CinemaMod unified dashboard:
 * - Bundled Pretendard font with dynamic luminance contrast
 * - Draggable header (saves position offset in VideoSettings)
 * - Now Playing hero card with thumbnail, interactive seek bar, vector playback controls
 * - Rounded queue list with custom thin scrollbar
 * - Sleek footer volume slider + CC/Resolution/FPS pills
 */
public class VideoQueueScreen extends Screen {

    protected static KeyMapping keyBinding;

    public VideoQueueWidget videoQueueWidget;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int headerH;
    private int nowPlayingY;
    private int nowPlayingH;
    private int listY;
    private int listH;
    private int footerY;
    private boolean shouldReloadScreen;

    // Header dragging
    private boolean draggingPanel;
    private boolean awaitingInitialRelease;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private int dragStartOffsetX;
    private int dragStartOffsetY;

    // Interactive seek bar bounds
    private int seekBarX;
    private int seekBarY;
    private int seekBarW;
    private int seekBarH;
    private boolean seekBarVisible;
    private boolean draggingSeekBar;
    private long dragPreviewSeconds;

    // Playback control buttons
    private ModernButton pauseResumeBtn;
    private ModernButton seekBack30Btn;
    private ModernButton seekBack10Btn;
    private ModernButton seekFwd10Btn;
    private ModernButton seekFwd30Btn;
    private ModernButton replayBtn;
    private ModernButton skipBtn;
    private ModernButton updateBtn;
    private ModernSlider volumeSlider;

    public VideoQueueScreen() {
        super(Component.translatable("gui.cinemamod.queue.title"));
    }

    @Override
    protected void init() {
        awaitingInitialRelease = isQueueKeyPhysicallyDown();
        drainQueueKeyClicks();

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient.getVideoSettings();
        boolean compact = settings.isUiCompactMode();
        float widthScale = settings.getUiScaleWidth();

        int maxAvailW = Math.max(120, this.width - 12);
        int maxAvailH = Math.max(120, this.height - 12);
        int baseW = Math.round((compact ? 470 : 580) * widthScale);
        panelW = Math.min(maxAvailW, Math.max(Math.min(360, maxAvailW), Math.min(baseW, this.width - 16)));
        panelH = Math.min(maxAvailH, Math.max(Math.min(220, maxAvailH), Math.min(compact ? 302 : 362, this.height - 16)));

        int maxOffX = Math.max(0, (this.width - panelW) / 2 - 4);
        int maxOffY = Math.max(0, (this.height - panelH) / 2 - 4);
        int offX = Math.max(-maxOffX, Math.min(maxOffX, settings.getUiOffsetX()));
        int offY = Math.max(-maxOffY, Math.min(maxOffY, settings.getUiOffsetY()));
        panelX = (this.width - panelW) / 2 + offX;
        panelY = (this.height - panelH) / 2 + offY;

        headerH = 30;
        int pad = 10;
        int btnY = panelY + 5;
        int btnH = 20;
        int rx = panelX + panelW - pad;

        // Close button
        rx -= 22;
        addRenderableWidget(new ModernButton(rx, btnY, 22, btnH, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        // Settings button
        int setW = btnWidth(font, "gui.cinemamod.v2.settingsbtn", 12, 16);
        rx -= setW + 4;
        addRenderableWidget(new ModernButton(rx, btnY, setW, btnH,
                Component.translatable("gui.cinemamod.v2.settingsbtn"),
                b -> mc.gui.setScreen(new VideoSettingsScreen(this)))
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.GEAR, 9));

        // Customize UI button
        int themeW = btnWidth(font, "gui.cinemamod.ui.short_btn", 12, 16);
        rx -= themeW + 4;
        addRenderableWidget(new ModernButton(rx, btnY, themeW, btnH,
                Component.translatable("gui.cinemamod.ui.short_btn"),
                b -> mc.gui.setScreen(new UiThemeSettingsScreen(this)))
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.PALETTE, 9));

        // History button
        int histW = btnWidth(font, "gui.cinemamod.v2.historybtn", 12, 16);
        rx -= histW + 4;
        addRenderableWidget(new ModernButton(rx, btnY, histW, btnH,
                Component.translatable("gui.cinemamod.v2.historybtn"),
                b -> mc.gui.setScreen(new VideoHistoryScreen(this)))
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.HISTORY, 9));

        // Browser button
        int brW = btnWidth(font, "gui.cinemamod.v2.browserbtn", 12, 16);
        rx -= brW + 4;
        addRenderableWidget(new ModernButton(rx, btnY, brW, btnH,
                Component.translatable("gui.cinemamod.v2.browserbtn"),
                b -> mc.gui.setScreen(new VideoRequestBrowser(this)))
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.BROWSER, 9));

        // Optional update badge (supports one-click auto-update when available)
        updateBtn = null;
        if (UpdateChecker.isUpdateAvailable() && settings.isCheckUpdates() && rx - (panelX + 120) >= 82) {
            Component upd = updateButtonLabel();
            int uw = Math.min(rx - (panelX + 120), Math.max(76, UiTheme.width(font, upd) + 14));
            rx -= uw + 4;
            updateBtn = addRenderableWidget(new ModernButton(rx, btnY, uw, btnH, upd, b -> onUpdateButtonClicked())
                    .variant(ModernButton.Variant.ACCENT));
        }

        // Now Playing Hero Card
        boolean showNowPlaying = settings.isUiShowNowPlaying();
        nowPlayingY = panelY + headerH + 8;
        nowPlayingH = showNowPlaying ? (compact ? 78 : 90) : 0;

        if (showNowPlaying) {
            int cardX = panelX + pad;
            int cardW = panelW - pad * 2;
            int thumbH = nowPlayingH - 14;
            int thumbW = Math.round(thumbH * 16f / 9f);
            int ctrlX = cardX + 10 + thumbW + 10;
            int ctrlY = nowPlayingY + nowPlayingH - 24;
            int cBtnH = 18;
            int gap = 3;
            int maxRight = cardX + cardW - 8;

            int x = ctrlX;
            seekBack30Btn = addRenderableWidget(new ModernButton(x, ctrlY, 32, cBtnH,
                    Component.literal("-30s"), b -> performRelativeSeek(-30))
                    .variant(ModernButton.Variant.SURFACE).radius(5));
            x += 32 + gap;

            seekBack10Btn = addRenderableWidget(new ModernButton(x, ctrlY, 32, cBtnH,
                    Component.literal("-10s"), b -> performRelativeSeek(-10))
                    .variant(ModernButton.Variant.SURFACE).radius(5));
            x += 32 + gap;

            int playW = Math.max(54, btnWidth(font, "gui.cinemamod.v2.pause", 11, 14));
            pauseResumeBtn = addRenderableWidget(new ModernButton(x, ctrlY, playW, cBtnH,
                    pauseLabel(isCurrentPaused()), b -> performTogglePause())
                    .variant(ModernButton.Variant.ACCENT)
                    .icon(isCurrentPaused() ? ModernIcons.Icon.PLAY : ModernIcons.Icon.PAUSE, 8)
                    .radius(5));
            x += playW + gap;

            seekFwd10Btn = addRenderableWidget(new ModernButton(x, ctrlY, 32, cBtnH,
                    Component.literal("+10s"), b -> performRelativeSeek(10))
                    .variant(ModernButton.Variant.SURFACE).radius(5));
            x += 32 + gap;

            seekFwd30Btn = addRenderableWidget(new ModernButton(x, ctrlY, 32, cBtnH,
                    Component.literal("+30s"), b -> performRelativeSeek(30))
                    .variant(ModernButton.Variant.SURFACE).radius(5));
            x += 32 + gap + 2;

            if (x + 22 <= maxRight) {
                replayBtn = addRenderableWidget(new ModernButton(x, ctrlY, 22, cBtnH,
                        Component.empty(), b -> performReplay())
                        .variant(ModernButton.Variant.GHOST)
                        .icon(ModernIcons.Icon.REPLAY, 9)
                        .tooltip(Component.translatable("gui.cinemamod.v2.replay"))
                        .radius(5));
                x += 22 + gap;
            }
            int skipW = Math.max(46, btnWidth(font, "gui.cinemamod.v2.skip", 11, 14));
            if (x + skipW <= maxRight) {
                skipBtn = addRenderableWidget(new ModernButton(x, ctrlY, skipW, cBtnH,
                        Component.translatable("gui.cinemamod.v2.skip"), b -> performVoteSkip())
                        .variant(ModernButton.Variant.SURFACE)
                        .icon(ModernIcons.Icon.SKIP, 8)
                        .tooltip(Component.translatable("gui.cinemamod.v2.skip.hint"))
                        .radius(5));
            } else if (maxRight - x >= 22) {
                skipBtn = addRenderableWidget(new ModernButton(maxRight - 22, ctrlY, 22, cBtnH,
                        Component.empty(), b -> performVoteSkip())
                        .variant(ModernButton.Variant.SURFACE)
                        .icon(ModernIcons.Icon.SKIP, 8)
                        .tooltip(Component.translatable("gui.cinemamod.v2.skip.hint"))
                        .radius(5));
            }
        }

        // Footer bar
        int footerH = 34;
        footerY = panelY + panelH - footerH - 4;

        // Queue list
        listY = nowPlayingY + (showNowPlaying ? nowPlayingH + 18 : 16);
        listH = Math.max(48, footerY - listY - 8);
        int rowHeight = compact ? 26 : 32;

        videoQueueWidget = new VideoQueueWidget(this, mc, panelX + pad, listY, panelW - pad * 2, listH, rowHeight);
        addRenderableWidget(videoQueueWidget);

        // Footer controls: [Volume Slider] [CC] [1080p] [60fps]
        int fy = footerY + 7;
        int fBtnH = 20;
        int ccW = Math.max(52, UiTheme.width(font, ccLabel(settings.isSubtitlesEnabled())) + 14);
        int resW = 48;
        int fpsW = 50;
        int rightBlockW = ccW + 5 + resW + 5 + fpsW;
        int sliderW = Math.max(100, panelW - pad * 2 - rightBlockW - 8);
        int fx = panelX + pad;

        volumeSlider = addRenderableWidget(new ModernSlider(
                fx, fy, sliderW, fBtnH,
                Component.empty(),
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
                .inline()
                .onRelease(settings::saveAsync));
        fx += sliderW + 8;

        addRenderableWidget(new ModernButton(fx, fy, ccW, fBtnH, ccLabel(settings.isSubtitlesEnabled()), btn -> {
            boolean next = !settings.isSubtitlesEnabled();
            settings.setSubtitlesEnabled(next);
            settings.saveAsync();
            modClient.getScreenManager().applySubtitlesToAll(next);
            btn.setMessage(ccLabel(next));
            btn.setSelected(next);
        }).selected(settings.isSubtitlesEnabled()));
        fx += ccW + 5;

        addRenderableWidget(new ModernButton(fx, fy, resW, fBtnH,
                Component.translatable("gui.cinemamod.v2.resolution", settings.getBrowserResolution()),
                btn -> {
                    settings.setNextBrowserResolution();
                    settings.saveAsync();
                    btn.setMessage(Component.translatable("gui.cinemamod.v2.resolution", settings.getBrowserResolution()));
                    shouldReloadScreen = true;
                }));
        fx += resW + 5;

        addRenderableWidget(new ModernButton(fx, fy, fpsW, fBtnH,
                Component.translatable("gui.cinemamod.v2.fps", settings.getBrowserRefreshRate()),
                btn -> {
                    settings.setNextBrowserRefreshRate();
                    settings.saveAsync();
                    btn.setMessage(Component.translatable("gui.cinemamod.v2.fps", settings.getBrowserRefreshRate()));
                    shouldReloadScreen = true;
                }));

        updatePlaybackButtonStates();
    }

    private static int btnWidth(Font font, String langKey, int iconReserve, int pad) {
        return UiTheme.width(font, Component.translatable(langKey)) + iconReserve + pad;
    }

    private com.cinemamod.fabric.screen.Screen activeScreen() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        return modClient != null && modClient.getScreenManager() != null
                ? modClient.getScreenManager().getPrimaryActiveScreen()
                : null;
    }

    private boolean isCurrentPaused() {
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        return s != null && s.isPaused();
    }

    private static Component pauseLabel(boolean paused) {
        return Component.translatable(paused ? "gui.cinemamod.v2.resume" : "gui.cinemamod.v2.pause");
    }

    private static Component updateButtonLabel() {
        return switch (UpdateChecker.getAutoUpdateStatus()) {
            case DOWNLOADING -> Component.translatable("gui.cinemamod.update.downloading",
                    Math.round(UpdateChecker.getDownloadProgress() * 100f));
            case VERIFYING -> Component.translatable("gui.cinemamod.update.verifying");
            case STAGED_READY -> Component.translatable("gui.cinemamod.update.restart_apply");
            case FAILED -> Component.translatable("gui.cinemamod.update.failed_short");
            default -> Component.translatable("gui.cinemamod.update.badge", UpdateChecker.getLatestVersion());
        };
    }

    private static void onUpdateButtonClicked() {
        if (UpdateChecker.canAutoUpdate()) {
            switch (UpdateChecker.getAutoUpdateStatus()) {
                case STAGED_READY -> UpdateChecker.requestExitAndApplyUpdate();
                case IDLE, FAILED -> UpdateChecker.startAutoUpdate();
                default -> { }
            }
        } else {
            UpdateChecker.openReleasePage();
        }
    }

    private static Component ccLabel(boolean enabled) {
        return Component.translatable("gui.cinemamod.v2.cc_state", enabled ? "ON" : "OFF");
    }

    private void sendServerCommand(String cmd) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(cmd);
        }
    }

    private boolean isCurrentVideoOwned() {
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) {
            return false;
        }
        return OwnedVideoTracker.isOwnedByLocalPlayer(s.getVideo().getVideoInfo());
    }

    private void performTogglePause() {
        if (!isCurrentVideoOwned()) return;
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null) return;
        boolean nowPaused = s.togglePaused();
        sendServerCommand(nowPaused ? "pause" : "resume");
        if (pauseResumeBtn != null) {
            pauseResumeBtn.setMessage(pauseLabel(nowPaused));
            pauseResumeBtn.setIcon(nowPaused ? ModernIcons.Icon.PLAY : ModernIcons.Icon.PAUSE);
        }
    }

    private void performRelativeSeek(long deltaSec) {
        if (!isCurrentVideoOwned()) return;
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) return;
        if (s.getVideo().getVideoInfo().isLivestream()) return;
        s.seekRelativeSeconds(deltaSec);
        sendServerCommand("seek " + (deltaSec >= 0 ? "+" + deltaSec : String.valueOf(deltaSec)));
    }

    private void performAbsoluteSeek(long targetSec) {
        if (!isCurrentVideoOwned()) return;
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) return;
        if (s.getVideo().getVideoInfo().isLivestream()) return;
        long dur = Math.max(0L, s.getVideo().getVideoInfo().getDurationSeconds());
        long clamped = Math.max(0L, dur > 0 ? Math.min(targetSec, dur) : targetSec);
        s.seekToSeconds(clamped);
        sendServerCommand("seek " + clamped);
    }

    private void performReplay() {
        if (!isCurrentVideoOwned()) return;
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null) return;
        s.setPaused(false);
        s.seekToSeconds(0L);
        sendServerCommand("replay");
    }

    private void performVoteSkip() {
        sendServerCommand("voteskip");
    }

    private void updatePlaybackButtonStates() {
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        Video v = s != null ? s.getVideo() : null;
        VideoInfo info = v != null ? v.getVideoInfo() : null;
        boolean hasVideo = info != null;
        boolean owned = hasVideo && OwnedVideoTracker.isOwnedByLocalPlayer(info);
        boolean seekable = owned && !info.isLivestream() && info.getDurationSeconds() > 0;
        boolean paused = hasVideo && s.isPaused();

        if (pauseResumeBtn != null) {
            pauseResumeBtn.visible = hasVideo;
            pauseResumeBtn.active = owned;
            pauseResumeBtn.setMessage(pauseLabel(paused));
            pauseResumeBtn.setIcon(paused ? ModernIcons.Icon.PLAY : ModernIcons.Icon.PAUSE);
        }
        if (seekBack30Btn != null) { seekBack30Btn.visible = hasVideo; seekBack30Btn.active = seekable; }
        if (seekBack10Btn != null) { seekBack10Btn.visible = hasVideo; seekBack10Btn.active = seekable; }
        if (seekFwd10Btn != null) { seekFwd10Btn.visible = hasVideo; seekFwd10Btn.active = seekable; }
        if (seekFwd30Btn != null) { seekFwd30Btn.visible = hasVideo; seekFwd30Btn.active = seekable; }
        if (replayBtn != null) { replayBtn.visible = hasVideo; replayBtn.active = seekable; }
        if (skipBtn != null) { skipBtn.visible = hasVideo; skipBtn.active = hasVideo; }
        if (updateBtn != null) { updateBtn.setMessage(updateButtonLabel()); }
    }

    private boolean isInSeekBar(double mx, double my) {
        if (!seekBarVisible || seekBarW <= 0) return false;
        return mx >= seekBarX - 4 && mx <= seekBarX + seekBarW + 4
                && my >= seekBarY - 6 && my <= seekBarY + seekBarH + 6;
    }

    private long mouseXToSeconds(double mx) {
        com.cinemamod.fabric.screen.Screen s = activeScreen();
        if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null || seekBarW <= 0) {
            return 0L;
        }
        long dur = Math.max(0L, s.getVideo().getVideoInfo().getDurationSeconds());
        double ratio = Math.max(0.0, Math.min(1.0, (mx - seekBarX) / (double) seekBarW));
        return Math.round(ratio * dur);
    }

    private boolean isInHeaderDragZone(double mx, double my) {
        return mx >= panelX && mx <= panelX + panelW
                && my >= panelY && my <= panelY + headerH;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && isInSeekBar(event.x(), event.y()) && isCurrentVideoOwned()) {
            draggingSeekBar = true;
            dragPreviewSeconds = mouseXToSeconds(event.x());
            return true;
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        if (!handled && event.button() == InputConstants.MOUSE_BUTTON_LEFT && isInHeaderDragZone(event.x(), event.y())) {
            VideoSettings settings = CinemaModClient.getInstance().getVideoSettings();
            draggingPanel = true;
            dragStartMouseX = event.x();
            dragStartMouseY = event.y();
            dragStartOffsetX = settings.getUiOffsetX();
            dragStartOffsetY = settings.getUiOffsetY();
            return true;
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingPanel && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            VideoSettings settings = CinemaModClient.getInstance().getVideoSettings();
            int maxOffX = Math.max(0, (this.width - panelW) / 2 - 4);
            int maxOffY = Math.max(0, (this.height - panelH) / 2 - 4);
            int nextX = Math.max(-maxOffX, Math.min(maxOffX, dragStartOffsetX + (int) Math.round(event.x() - dragStartMouseX)));
            int nextY = Math.max(-maxOffY, Math.min(maxOffY, dragStartOffsetY + (int) Math.round(event.y() - dragStartMouseY)));
            int targetPanelX = (this.width - panelW) / 2 + nextX;
            int targetPanelY = (this.height - panelH) / 2 + nextY;
            int dx = targetPanelX - panelX;
            int dy = targetPanelY - panelY;
            settings.setUiOffsetX(nextX);
            settings.setUiOffsetY(nextY);
            if (dx != 0 || dy != 0) {
                panelX = targetPanelX;
                panelY = targetPanelY;
                nowPlayingY += dy;
                listY += dy;
                footerY += dy;
                seekBarX += dx;
                seekBarY += dy;
                for (GuiEventListener child : this.children()) {
                    if (child instanceof AbstractWidget widget) {
                        widget.setX(widget.getX() + dx);
                        widget.setY(widget.getY() + dy);
                    }
                }
            }
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingSeekBar && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingSeekBar = false;
            long target = mouseXToSeconds(event.x());
            performAbsoluteSeek(target);
            return true;
        }
        if (draggingPanel && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingPanel = false;
            CinemaModClient.getInstance().getVideoSettings().saveAsync();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        UiTheme.drawGlassPanel(graphics, panelX, panelY, panelW, panelH);
        UiTheme.drawHeaderStrip(graphics, panelX, panelY, panelW, headerH);
        graphics.fill(panelX + 10, footerY, panelX + panelW - 10, footerY + 1, UiTheme.subtleBorder());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        updatePlaybackButtonStates();

        if (draggingSeekBar) {
            dragPreviewSeconds = mouseXToSeconds(mouseX);
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        CinemaModClient modClient = CinemaModClient.getInstance();
        int pad = 10;

        int queueCount = videoQueueWidget != null ? videoQueueWidget.children().size() : 0;
        long totalSeconds = 0L;
        for (QueuedVideo qv : modClient.getVideoQueue().getVideos()) {
            if (qv.getVideoInfo() != null && !qv.getVideoInfo().isLivestream()) {
                totalSeconds += qv.getVideoInfo().getDurationSeconds();
            }
        }

        // Accent dot + bold header title
        UiTheme.drawRoundedRect(graphics, panelX + pad + 1, panelY + 11, 7, 7, 3, UiTheme.accent());
        String headerTitle = Component.translatable("gui.cinemamod.v2.queue").getString() + " (" + queueCount + ")";
        UiTheme.drawBoldText(graphics, font, headerTitle, panelX + pad + 13, panelY + UiTheme.textOffsetY(headerH), UiTheme.textPrimary());

        if (totalSeconds > 0) {
            int titleW = UiTheme.widthBold(font, headerTitle);
            String totalStr = Component.translatable("gui.cinemamod.v2.total", formatTime(totalSeconds)).getString();
            int pillW = UiTheme.width(font, totalStr) + 12;
            int pillX = panelX + pad + 13 + titleW + 8;
            UiTheme.drawPill(graphics, pillX, panelY + 8, pillW, 14, UiTheme.accentSoft(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.35f));
            UiTheme.drawCenteredText(graphics, font, totalStr, pillX + pillW / 2, panelY + 8 + UiTheme.textOffsetY(14), UiTheme.accentStrong());
        }

        if (nowPlayingH > 0) {
            renderNowPlayingCard(graphics, font, panelX + pad, nowPlayingY, panelW - pad * 2, nowPlayingH, mouseX, mouseY);
        } else {
            seekBarVisible = false;
        }

        // Section label above queue list
        String qHeader = Component.translatable("gui.cinemamod.queue.header", queueCount).getString();
        UiTheme.drawBoldText(graphics, font, qHeader, panelX + pad + 2, listY - 12, UiTheme.textMuted());

        String closeHint = Component.translatable("gui.cinemamod.v2.closehint").getString();
        UiTheme.drawText(graphics, font, closeHint,
                panelX + panelW - pad - UiTheme.width(font, closeHint), listY - 12, UiTheme.textMuted());

        if (videoQueueWidget != null && videoQueueWidget.children().isEmpty()) {
            UiTheme.drawCenteredText(graphics, font,
                    Component.translatable("gui.cinemamod.queue.empty"),
                    panelX + panelW / 2, listY + listH / 2 - 4, UiTheme.textMuted());
        }
    }

    private void renderNowPlayingCard(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        int cardR = Math.min(UiTheme.cornerRadius(), 8);
        UiTheme.drawRoundedBox(g, x, y, w, h, cardR, UiTheme.cardBg(), UiTheme.subtleBorder());
        UiTheme.drawRoundedRect(g, x + 2, y + Math.max(4, cardR), 3, Math.max(8, h - Math.max(8, cardR * 2)), 1, UiTheme.accent());

        com.cinemamod.fabric.screen.Screen active = activeScreen();
        Video video = active != null ? active.getVideo() : null;
        VideoInfo info = video != null ? video.getVideoInfo() : null;

        int thumbH = h - 14;
        int thumbW = Math.round(thumbH * 16f / 9f);
        int tx = x + 10;
        int ty = y + 7;
        int contentX = tx + thumbW + 10;
        int contentW = Math.max(60, w - (contentX - x) - 10);

        if (info == null) {
            seekBarVisible = false;
            UiTheme.drawRoundedBox(g, tx, ty, thumbW, thumbH, 5, UiTheme.progressTrack(), UiTheme.subtleBorder());
            ModernIcons.draw(g, ModernIcons.Icon.PLAY, tx + thumbW / 2 - 6, ty + thumbH / 2 - 6, 12, UiTheme.textMuted());
            String np = Component.translatable("gui.cinemamod.v2.nowplaying").getString();
            int npW = UiTheme.width(font, np) + 12;
            UiTheme.drawPill(g, contentX, y + 10, npW, 14, UiTheme.accentSoft(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.4f));
            UiTheme.drawCenteredText(g, font, np, contentX + npW / 2, y + 10 + UiTheme.textOffsetY(14), UiTheme.accentStrong());
            UiTheme.drawText(g, font, Component.translatable("gui.cinemamod.v2.nothingplaying"), contentX, y + 30, UiTheme.textMuted());
            return;
        }

        // Thumbnail
        Identifier thumb = ImageUtil.getThumbnailForVideo(info);
        if (thumb != null) {
            g.blit(thumb, tx, ty, tx + thumbW, ty + thumbH, 0f, 1f, 0f, 1f);
            UiTheme.drawRoundedBorder(g, tx, ty, thumbW, thumbH, 2, UiTheme.subtleBorder());
        } else {
            UiTheme.drawRoundedBox(g, tx, ty, thumbW, thumbH, 5, UiTheme.progressTrack(), UiTheme.subtleBorder());
            ModernIcons.draw(g, ModernIcons.Icon.PLAY, tx + thumbW / 2 - 5, ty + thumbH / 2 - 5, 10, UiTheme.textMuted());
        }

        // Status pill
        String statusText = active.isPaused()
                ? Component.translatable("gui.cinemamod.v2.paused_badge").getString()
                : Component.translatable("gui.cinemamod.v2.nowplaying").getString();
        int badgeFill = active.isPaused() ? UiTheme.withAlpha(0xF59E0B, 0.24f) : UiTheme.accentSoft();
        int badgeBorder = active.isPaused() ? UiTheme.withAlpha(0xF59E0B, 0.55f) : UiTheme.withAlpha(UiTheme.accentRgb(), 0.45f);
        int badgeFg = active.isPaused() ? UiTheme.warningColor() : UiTheme.accentStrong();
        int badgeW = UiTheme.width(font, statusText) + 12;
        UiTheme.drawPill(g, contentX, y + 7, badgeW, 13, badgeFill, badgeBorder);
        UiTheme.drawCenteredText(g, font, statusText, contentX + badgeW / 2, y + 7 + UiTheme.textOffsetY(13), badgeFg);

        if (!info.getPoster().isEmpty()) {
            String by = Component.translatable("gui.cinemamod.v2.by", info.getPoster()).getString();
            int avail = Math.max(20, contentW - badgeW - (info.isLivestream() ? 46 : 8));
            UiTheme.drawText(g, font, UiTheme.trim(font, by, avail), contentX + badgeW + 6, y + 9, UiTheme.textMuted());
        }

        if (info.isLivestream()) {
            String live = Component.translatable("gui.cinemamod.v2.live").getString();
            int lw = UiTheme.width(font, live) + 12;
            int lx = x + w - 10 - lw;
            UiTheme.drawPill(g, lx, y + 7, lw, 13, UiTheme.accent(), UiTheme.accent());
            UiTheme.drawCenteredText(g, font, live, lx + lw / 2, y + 7 + UiTheme.textOffsetY(13), UiTheme.textOnAccent());
        }

        // Bold video title
        String title = UiTheme.trim(font, info.getTitle(), contentW);
        UiTheme.drawBoldText(g, font, title, contentX, y + 25, UiTheme.textPrimary());

        // Interactive rounded seek bar
        int barY = y + h - 39;
        int barH = 5;
        if (!info.isLivestream() && info.getDurationSeconds() > 0) {
            long dur = info.getDurationSeconds();
            long shownSec = draggingSeekBar ? dragPreviewSeconds : active.getElapsedSeconds();
            shownSec = Math.max(0L, Math.min(dur, shownSec));
            float progress = Math.max(0f, Math.min(1f, (float) shownSec / (float) dur));

            String timeStr = formatTime(shownSec) + " / " + formatTime(dur);
            int timeW = UiTheme.width(font, timeStr);
            int barW = Math.max(50, contentW - timeW - 10);

            seekBarX = contentX;
            seekBarY = barY;
            seekBarW = barW;
            seekBarH = barH;
            seekBarVisible = true;

            boolean owned = OwnedVideoTracker.isOwnedByLocalPlayer(info);
            boolean hovered = (draggingSeekBar && owned) || isInSeekBar(mouseX, mouseY);
            UiTheme.drawRoundedRect(g, seekBarX, seekBarY, seekBarW, seekBarH, 2, UiTheme.progressTrack());

            int filledW = Math.round(seekBarW * progress);
            if (filledW > 0) {
                UiTheme.drawRoundedRect(g, seekBarX, seekBarY, Math.max(4, filledW), seekBarH, 2, UiTheme.accent());
            }

            if (owned) {
                int knobX = seekBarX + filledW;
                int knobSize = hovered ? 11 : 9;
                int kx = Math.max(seekBarX - 1, Math.min(seekBarX + seekBarW - knobSize + 1, knobX - knobSize / 2));
                int ky = seekBarY + seekBarH / 2 - knobSize / 2;
                UiTheme.drawRoundedBox(g, kx, ky, knobSize, knobSize, knobSize / 2, 0xFFFFFFFF, UiTheme.accent());
            }

            UiTheme.drawText(g, font, timeStr, seekBarX + seekBarW + 8, seekBarY - 2,
                    draggingSeekBar ? UiTheme.textPrimary() : UiTheme.textMuted());

            if (hovered && !draggingSeekBar) {
                if (owned) {
                    long hoverSec = mouseXToSeconds(mouseX);
                    g.setTooltipForNextFrame(font,
                            UiTheme.styled(Component.translatable("gui.cinemamod.v2.seek_tooltip", formatTime(hoverSec))),
                            mouseX, mouseY);
                } else {
                    g.setTooltipForNextFrame(font,
                            UiTheme.styled(Component.translatable("gui.cinemamod.v2.seek_owner_only")),
                            mouseX, mouseY);
                }
            }
        } else {
            seekBarVisible = false;
            UiTheme.drawRoundedRect(g, contentX, barY, contentW, 4, 2, UiTheme.accentSoft());
        }
    }

    private static String formatTime(long totalSec) {
        long s = Math.max(0L, totalSec);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long rem = s % 60L;
        if (h > 0) {
            return String.format("%d:%02d:%02d", h, m, rem);
        }
        return String.format("%d:%02d", m, rem);
    }

    @Override
    public void tick() {
        super.tick();
        if (awaitingInitialRelease && !isQueueKeyPhysicallyDown()) {
            awaitingInitialRelease = false;
        }
        drainQueueKeyClicks();
    }

    @Override
    public void onClose() {
        draggingSeekBar = false;
        draggingPanel = false;
        drainQueueKeyClicks();
        super.onClose();
        if (shouldReloadScreen) {
            CinemaModClient.getInstance().getScreenManager().reloadAll();
        }
        NetworkUtil.sendShowVideoTimelinePacket();
    }

    @Override
    public void removed() {
        draggingSeekBar = false;
        draggingPanel = false;
        super.removed();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (matchesQueueKey(event)) {
            if (!awaitingInitialRelease) {
                drainQueueKeyClicks();
                onClose();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (matchesQueueKey(event)) {
            awaitingInitialRelease = false;
            return true;
        }
        return super.keyReleased(event);
    }

    public static KeyMapping getKeyBinding() {
        return keyBinding;
    }

    static boolean matchesQueueKey(KeyEvent event) {
        return keyBinding != null && keyBinding.matches(event);
    }

    static boolean isQueueKeyPhysicallyDown() {
        if (keyBinding == null) {
            return false;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(keyBinding);
        if (bound != null && bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0) {
            return InputConstants.isKeyDown(bound.getValue());
        }
        return keyBinding.isDown();
    }

    static void drainQueueKeyClicks() {
        if (keyBinding != null) {
            while (keyBinding.consumeClick()) {
                // drain queued presses so closing never immediately reopens
            }
        }
    }

    public static void registerKeyInput() {
        keyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.openvideoqueue",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_R,
                CinemaModClient.KEYBIND_CATEGORY
        ));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (keyBinding == null) {
                return;
            }
            boolean clicked = false;
            while (keyBinding.consumeClick()) {
                clicked = true;
            }
            if (!clicked || client.gui.screen() != null) {
                return;
            }
            CinemaModClient modClient = CinemaModClient.getInstance();
            if (modClient != null && modClient.isCinemaServerActive()) {
                CinemaUiManager.openQueue(null);
            } else if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("gui.cinemamod.queue.server_inactive"));
            }
        });
    }

}
