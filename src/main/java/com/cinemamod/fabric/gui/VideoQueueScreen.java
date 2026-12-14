package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.widget.VideoQueueWidget;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.util.UpdateChecker;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Modern Neo-style unified CinemaMod dashboard combining:
 * - Now Playing card (thumbnail, title, author, live progress bar)
 * - Scrollable queue list with voting & removal
 * - Quick bottom bar (Cinema Volume slider, CC subtitles, resolution, FPS)
 * - Quick access to Request Browser, UI Theme Editor, Settings, and Update badge
 */
public class VideoQueueScreen extends Screen {

    protected static KeyMapping keyBinding;

    public VideoQueueWidget videoQueueWidget;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int nowPlayingY;
    private int nowPlayingH;
    private int listY;
    private int listH;
    private int footerY;
    private boolean shouldReloadScreen;

    public VideoQueueScreen() {
        super(Component.translatable("gui.cinemamod.queue.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient.getVideoSettings();
        boolean compact = settings.isUiCompactMode();

        panelW = Math.min(compact ? 420 : 540, this.width - 20);
        panelH = Math.min(compact ? 270 : 328, this.height - 20);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int headerH = 26;
        int pad = 8;

        // Top-right action buttons
        int btnY = panelY + 3;
        int rx = panelX + panelW - pad;

        rx -= 20;
        addRenderableWidget(Button.builder(Component.literal("X"), b -> onClose())
                .bounds(rx, btnY, 20, 20).build());

        rx -= 50 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.settingsbtn"),
                        b -> mc.gui.setScreen(new VideoSettingsScreen(this)))
                .bounds(rx, btnY, 50, 20).build());

        rx -= 44 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.ui.short_btn"),
                        b -> mc.gui.setScreen(new UiThemeSettingsScreen(this)))
                .bounds(rx, btnY, 44, 20).build());

        rx -= 58 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.browserbtn"),
                        b -> mc.gui.setScreen(new VideoRequestBrowser()))
                .bounds(rx, btnY, 58, 20).build());

        if (UpdateChecker.isUpdateAvailable() && settings.isCheckUpdates() && rx - (panelX + 130) >= 88) {
            rx -= 84 + 4;
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.cinemamod.update.badge", UpdateChecker.getLatestVersion()),
                            b -> UpdateChecker.openReleasePage())
                    .bounds(rx, btnY, 84, 20).build());
        }

        // Now Playing section
        boolean showNowPlaying = settings.isUiShowNowPlaying();
        nowPlayingY = panelY + headerH + 6;
        nowPlayingH = showNowPlaying ? (compact ? 48 : 58) : 0;

        // Footer bar height
        int footerH = 30;
        footerY = panelY + panelH - footerH - 4;

        // Queue list
        listY = nowPlayingY + (showNowPlaying ? nowPlayingH + 16 : 12);
        listH = Math.max(44, footerY - listY - 6);
        int rowHeight = compact ? 20 : 28;

        videoQueueWidget = new VideoQueueWidget(this, mc, panelX + pad, listY, panelW - pad * 2, listH, rowHeight);
        addRenderableWidget(videoQueueWidget);

        // Footer controls: [Volume Slider] [CC] [720p] [30fps]
        int fy = footerY + 5;
        int rightBlockW = 46 + 4 + 46 + 4 + 48;
        int sliderW = Math.max(90, panelW - pad * 2 - rightBlockW - 6);
        int fx = panelX + pad;

        addRenderableWidget(new CinemaVolumeSlider(fx, fy, sliderW, 20));
        fx += sliderW + 6;

        addRenderableWidget(Button.builder(ccLabel(settings.isSubtitlesEnabled()), btn -> {
            boolean next = !settings.isSubtitlesEnabled();
            settings.setSubtitlesEnabled(next);
            settings.saveAsync();
            modClient.getScreenManager().applySubtitlesToAll(next);
            btn.setMessage(ccLabel(next));
        }).bounds(fx, fy, 46, 20).build());
        fx += 50;

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.v2.resolution", settings.getBrowserResolution()),
                btn -> {
                    settings.setNextBrowserResolution();
                    settings.saveAsync();
                    btn.setMessage(Component.translatable("gui.cinemamod.v2.resolution", settings.getBrowserResolution()));
                    shouldReloadScreen = true;
                }
        ).bounds(fx, fy, 46, 20).build());
        fx += 50;

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.v2.fps", settings.getBrowserRefreshRate()),
                btn -> {
                    settings.setNextBrowserRefreshRate();
                    settings.saveAsync();
                    btn.setMessage(Component.translatable("gui.cinemamod.v2.fps", settings.getBrowserRefreshRate()));
                    shouldReloadScreen = true;
                }
        ).bounds(fx, fy, 48, 20).build());
    }

    private static Component ccLabel(boolean enabled) {
        return Component.translatable("gui.cinemamod.v2.cc_state", enabled ? "ON" : "OFF");
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        // Outer panel & accent top line
        UiTheme.drawBorderedBox(graphics, panelX, panelY, panelW, panelH, UiTheme.panelBg(), UiTheme.border());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 26, UiTheme.headerBg());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 2, UiTheme.accent());

        // Footer divider
        graphics.fill(panelX + 1, footerY, panelX + panelW - 1, footerY + 1, UiTheme.subtleBorder());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        int pad = 8;

        // Header title + total duration
        int queueCount = videoQueueWidget != null ? videoQueueWidget.children().size() : 0;
        long totalSeconds = 0L;
        for (QueuedVideo qv : modClient.getVideoQueue().getVideos()) {
            if (qv.getVideoInfo() != null && !qv.getVideoInfo().isLivestream()) {
                totalSeconds += qv.getVideoInfo().getDurationSeconds();
            }
        }
        String headerTitle = Component.translatable("gui.cinemamod.v2.queue").getString() + " (" + queueCount + ")";
        graphics.text(mc.font, headerTitle, panelX + pad + 2, panelY + 9, UiTheme.textPrimary(), false);

        if (totalSeconds > 0) {
            String totalStr = Component.translatable("gui.cinemamod.v2.total", formatTime(totalSeconds)).getString();
            int titleW = mc.font.width(headerTitle);
            graphics.text(mc.font, " • " + totalStr, panelX + pad + 4 + titleW, panelY + 9, UiTheme.textMuted(), false);
        }

        // Now Playing Card
        if (nowPlayingH > 0) {
            renderNowPlayingCard(graphics, mc, modClient, panelX + pad, nowPlayingY, panelW - pad * 2, nowPlayingH);
        }

        // Queue section label
        graphics.text(mc.font,
                Component.translatable("gui.cinemamod.queue.header", queueCount),
                panelX + pad + 2, listY - 10, UiTheme.textMuted(), false);

        // Close hint on right side above list
        Component closeHint = Component.translatable("gui.cinemamod.v2.closehint");
        graphics.text(mc.font, closeHint,
                panelX + panelW - pad - mc.font.width(closeHint), listY - 10, UiTheme.textMuted(), false);

        // Empty state message
        if (videoQueueWidget != null && videoQueueWidget.children().isEmpty()) {
            graphics.centeredText(mc.font,
                    Component.translatable("gui.cinemamod.queue.empty"),
                    panelX + panelW / 2, listY + listH / 2 - 4, UiTheme.textMuted());
        }
    }

    private void renderNowPlayingCard(GuiGraphicsExtractor g, Minecraft mc, CinemaModClient modClient, int x, int y, int w, int h) {
        UiTheme.drawBorderedBox(g, x, y, w, h, UiTheme.cardBg(), UiTheme.subtleBorder());
        g.fill(x, y, x + 3, y + h, UiTheme.accent());

        com.cinemamod.fabric.screen.Screen active = modClient.getScreenManager().getPrimaryActiveScreen();
        Video video = active != null ? active.getVideo() : null;
        VideoInfo info = video != null ? video.getVideoInfo() : null;

        if (info == null) {
            g.text(mc.font, Component.translatable("gui.cinemamod.v2.nowplaying"), x + 10, y + 8, UiTheme.accent(), false);
            g.text(mc.font, Component.translatable("gui.cinemamod.v2.nothingplaying"), x + 10, y + 24, UiTheme.textMuted(), false);
            return;
        }

        int thumbH = h - 10;
        int thumbW = Math.round(thumbH * 16f / 9f);
        int tx = x + 8;
        int ty = y + 5;
        Identifier thumb = ImageUtil.getCachedTextureIfReady(info.getThumbnailUrl());
        if (thumb != null) {
            g.blit(thumb, tx, ty, tx + thumbW, ty + thumbH, 0f, 1f, 0f, 1f);
        } else {
            g.fill(tx, ty, tx + thumbW, ty + thumbH, UiTheme.progressTrack());
        }

        int contentX = tx + thumbW + 10;
        int contentW = Math.max(60, w - (contentX - x) - 10);

        // Badge + Title
        Component npLabel = Component.translatable("gui.cinemamod.v2.nowplaying");
        g.text(mc.font, npLabel, contentX, y + 6, UiTheme.accent(), false);
        if (info.isLivestream()) {
            Component live = Component.translatable("gui.cinemamod.v2.live");
            int lw = mc.font.width(live);
            int lx = x + w - 10 - lw;
            g.fill(lx - 4, y + 4, lx + lw + 4, y + 15, UiTheme.accent());
            g.text(mc.font, live, lx, y + 6, 0xFFFFFFFF, false);
        }

        String title = trimToWidth(mc, info.getTitle(), contentW);
        g.text(mc.font, title, contentX, y + 18, UiTheme.textPrimary(), false);

        if (!info.getPoster().isEmpty() && h >= 54) {
            String by = Component.translatable("gui.cinemamod.v2.by", info.getPoster()).getString();
            g.text(mc.font, trimToWidth(mc, by, contentW), contentX, y + 30, UiTheme.textMuted(), false);
        }

        // Progress bar
        int barY = y + h - 10;
        int barH = 4;
        if (!info.isLivestream() && info.getDurationSeconds() > 0) {
            long elapsedSec = Math.max(0L, (NtpTimeSync.nowMillis() - video.getStartedAt()) / 1000L);
            long dur = info.getDurationSeconds();
            elapsedSec = Math.min(elapsedSec, dur);
            float progress = Math.max(0f, Math.min(1f, (float) elapsedSec / (float) dur));

            String timeStr = formatTime(elapsedSec) + " / " + formatTime(dur);
            int timeW = mc.font.width(timeStr);
            int barW = Math.max(40, contentW - timeW - 8);

            g.fill(contentX, barY, contentX + barW, barY + barH, UiTheme.progressTrack());
            int filledW = Math.round(barW * progress);
            if (filledW > 0) {
                g.fill(contentX, barY, contentX + filledW, barY + barH, UiTheme.accent());
            }
            g.text(mc.font, timeStr, contentX + barW + 6, barY - 2, UiTheme.textMuted(), false);
        } else {
            g.fill(contentX, barY, contentX + contentW, barY + barH, UiTheme.accentSoft());
        }
    }

    private static String trimToWidth(Minecraft mc, String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (mc.font.width(text) <= maxWidth) return text;
        String ellipsis = "...";
        return mc.font.plainSubstrByWidth(text, Math.max(10, maxWidth - mc.font.width(ellipsis))) + ellipsis;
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
    public void onClose() {
        super.onClose();
        if (shouldReloadScreen) {
            CinemaModClient.getInstance().getScreenManager().reloadAll();
        }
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
