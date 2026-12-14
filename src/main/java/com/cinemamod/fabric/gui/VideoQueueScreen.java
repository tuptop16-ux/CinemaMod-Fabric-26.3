package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Full-featured unified CinemaMod dashboard:
 * - Now Playing card with JPEG/PNG thumbnail, interactive click/drag Seek Bar,
 *   Pause/Resume, -30s/-10s/+10s/+30s seek buttons, Replay & VoteSkip
 * - Scrollable Queue list with thumbnails, voting, and removal
 * - Bottom control bar (Cinema Volume slider, CC toggle, Resolution, FPS)
 * - Header quick actions (Browser, History, UI Theme, Settings, Update badge)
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

    // Interactive seek bar bounds (computed in renderNowPlayingCard, used by mouse handlers)
    private int seekBarX;
    private int seekBarY;
    private int seekBarW;
    private int seekBarH;
    private boolean seekBarVisible;
    private boolean draggingSeekBar;
    private long dragPreviewSeconds;

    // Playback control buttons on the Now Playing card
    private Button pauseResumeBtn;
    private Button seekBack30Btn;
    private Button seekBack10Btn;
    private Button seekFwd10Btn;
    private Button seekFwd30Btn;
    private Button replayBtn;
    private Button skipBtn;

    public VideoQueueScreen() {
        super(Component.translatable("gui.cinemamod.queue.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient.getVideoSettings();
        boolean compact = settings.isUiCompactMode();

        panelW = Math.min(compact ? 450 : 560, this.width - 16);
        panelH = Math.min(compact ? 290 : 348, this.height - 16);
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

        rx -= 48 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.settingsbtn"),
                        b -> mc.gui.setScreen(new VideoSettingsScreen(this)))
                .bounds(rx, btnY, 48, 20).build());

        rx -= 42 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.ui.short_btn"),
                        b -> mc.gui.setScreen(new UiThemeSettingsScreen(this)))
                .bounds(rx, btnY, 42, 20).build());

        rx -= 38 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.historybtn"),
                        b -> mc.gui.setScreen(new VideoHistoryScreen()))
                .bounds(rx, btnY, 38, 20).build());

        rx -= 52 + 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.browserbtn"),
                        b -> mc.gui.setScreen(new VideoRequestBrowser()))
                .bounds(rx, btnY, 52, 20).build());

        if (UpdateChecker.isUpdateAvailable() && settings.isCheckUpdates() && rx - (panelX + 120) >= 78) {
            rx -= 74 + 4;
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.cinemamod.update.badge", UpdateChecker.getLatestVersion()),
                            b -> UpdateChecker.openReleasePage())
                    .bounds(rx, btnY, 74, 20).build());
        }

        // Now Playing section (tall enough for thumbnail + interactive seek bar + control buttons)
        boolean showNowPlaying = settings.isUiShowNowPlaying();
        nowPlayingY = panelY + headerH + 6;
        nowPlayingH = showNowPlaying ? (compact ? 74 : 84) : 0;

        if (showNowPlaying) {
            int cardX = panelX + pad;
            int cardW = panelW - pad * 2;
            int thumbH = nowPlayingH - 12;
            int thumbW = Math.round(thumbH * 16f / 9f);
            int ctrlX = cardX + 8 + thumbW + 10;
            int ctrlY = nowPlayingY + nowPlayingH - 21;
            int btnH = 16;
            int gap = 3;

            int x = ctrlX;
            seekBack30Btn = addRenderableWidget(Button.builder(Component.literal("-30s"), b -> performRelativeSeek(-30))
                    .bounds(x, ctrlY, 32, btnH).build());
            x += 32 + gap;

            seekBack10Btn = addRenderableWidget(Button.builder(Component.literal("-10s"), b -> performRelativeSeek(-10))
                    .bounds(x, ctrlY, 32, btnH).build());
            x += 32 + gap;

            pauseResumeBtn = addRenderableWidget(Button.builder(pauseLabel(isCurrentPaused()), b -> performTogglePause())
                    .bounds(x, ctrlY, 46, btnH).build());
            x += 46 + gap;

            seekFwd10Btn = addRenderableWidget(Button.builder(Component.literal("+10s"), b -> performRelativeSeek(10))
                    .bounds(x, ctrlY, 32, btnH).build());
            x += 32 + gap;

            seekFwd30Btn = addRenderableWidget(Button.builder(Component.literal("+30s"), b -> performRelativeSeek(30))
                    .bounds(x, ctrlY, 32, btnH).build());
            x += 32 + gap + 3;

            int maxRight = cardX + cardW - 6;
            if (x + 22 <= maxRight) {
                replayBtn = addRenderableWidget(Button.builder(Component.literal("↺"), b -> performReplay())
                        .tooltip(Tooltip.create(Component.translatable("gui.cinemamod.v2.replay")))
                        .bounds(x, ctrlY, 22, btnH).build());
                x += 22 + gap;
            }
            if (x + 36 <= maxRight) {
                skipBtn = addRenderableWidget(Button.builder(Component.translatable("gui.cinemamod.v2.skip"), b -> performVoteSkip())
                        .tooltip(Tooltip.create(Component.translatable("gui.cinemamod.v2.skip.hint")))
                        .bounds(x, ctrlY, 36, btnH).build());
            }
        }

        // Footer bar
        int footerH = 30;
        footerY = panelY + panelH - footerH - 4;

        // Queue list
        listY = nowPlayingY + (showNowPlaying ? nowPlayingH + 15 : 12);
        listH = Math.max(44, footerY - listY - 6);
        int rowHeight = compact ? 22 : 28;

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

        updatePlaybackButtonStates();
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

        if (pauseResumeBtn != null) {
            pauseResumeBtn.active = owned;
            pauseResumeBtn.setMessage(pauseLabel(hasVideo && s.isPaused()));
        }
        if (seekBack30Btn != null) seekBack30Btn.active = seekable;
        if (seekBack10Btn != null) seekBack10Btn.active = seekable;
        if (seekFwd10Btn != null) seekFwd10Btn.active = seekable;
        if (seekFwd30Btn != null) seekFwd30Btn.active = seekable;
        if (replayBtn != null) replayBtn.active = seekable;
        if (skipBtn != null) skipBtn.active = hasVideo;
    }

    private boolean isInSeekBar(double mx, double my) {
        if (!seekBarVisible || seekBarW <= 0) return false;
        return mx >= seekBarX - 4 && mx <= seekBarX + seekBarW + 4
                && my >= seekBarY - 5 && my <= seekBarY + seekBarH + 5;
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

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && isInSeekBar(event.x(), event.y()) && isCurrentVideoOwned()) {
            draggingSeekBar = true;
            dragPreviewSeconds = mouseXToSeconds(event.x());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingSeekBar && event.button() == 0) {
            draggingSeekBar = false;
            long target = mouseXToSeconds(event.x());
            performAbsoluteSeek(target);
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        UiTheme.drawBorderedBox(graphics, panelX, panelY, panelW, panelH, UiTheme.panelBg(), UiTheme.border());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 26, UiTheme.headerBg());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 2, UiTheme.accent());
        graphics.fill(panelX + 1, footerY, panelX + panelW - 1, footerY + 1, UiTheme.subtleBorder());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        updatePlaybackButtonStates();

        if (draggingSeekBar) {
            dragPreviewSeconds = mouseXToSeconds(mouseX);
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        int pad = 8;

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

        if (nowPlayingH > 0) {
            renderNowPlayingCard(graphics, mc, panelX + pad, nowPlayingY, panelW - pad * 2, nowPlayingH, mouseX, mouseY);
        } else {
            seekBarVisible = false;
        }

        graphics.text(mc.font,
                Component.translatable("gui.cinemamod.queue.header", queueCount),
                panelX + pad + 2, listY - 10, UiTheme.textMuted(), false);

        Component closeHint = Component.translatable("gui.cinemamod.v2.closehint");
        graphics.text(mc.font, closeHint,
                panelX + panelW - pad - mc.font.width(closeHint), listY - 10, UiTheme.textMuted(), false);

        if (videoQueueWidget != null && videoQueueWidget.children().isEmpty()) {
            graphics.centeredText(mc.font,
                    Component.translatable("gui.cinemamod.queue.empty"),
                    panelX + panelW / 2, listY + listH / 2 - 4, UiTheme.textMuted());
        }
    }

    private void renderNowPlayingCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h, int mouseX, int mouseY) {
        UiTheme.drawBorderedBox(g, x, y, w, h, UiTheme.cardBg(), UiTheme.subtleBorder());
        g.fill(x, y, x + 3, y + h, UiTheme.accent());

        com.cinemamod.fabric.screen.Screen active = activeScreen();
        Video video = active != null ? active.getVideo() : null;
        VideoInfo info = video != null ? video.getVideoInfo() : null;

        int thumbH = h - 12;
        int thumbW = Math.round(thumbH * 16f / 9f);
        int tx = x + 8;
        int ty = y + 6;
        int contentX = tx + thumbW + 10;
        int contentW = Math.max(60, w - (contentX - x) - 10);

        if (info == null) {
            seekBarVisible = false;
            UiTheme.drawBorderedBox(g, tx, ty, thumbW, thumbH, UiTheme.progressTrack(), UiTheme.subtleBorder());
            g.text(mc.font, Component.translatable("gui.cinemamod.v2.nowplaying"), contentX, y + 10, UiTheme.accent(), false);
            g.text(mc.font, Component.translatable("gui.cinemamod.v2.nothingplaying"), contentX, y + 26, UiTheme.textMuted(), false);
            return;
        }

        // Thumbnail (JPEG/PNG decoded via ImageUtil)
        Identifier thumb = ImageUtil.getThumbnailForVideo(info);
        if (thumb != null) {
            g.blit(thumb, tx, ty, tx + thumbW, ty + thumbH, 0f, 1f, 0f, 1f);
            // Crisp thin border around thumbnail
            g.fill(tx, ty, tx + thumbW, ty + 1, UiTheme.subtleBorder());
            g.fill(tx, ty + thumbH - 1, tx + thumbW, ty + thumbH, UiTheme.subtleBorder());
            g.fill(tx, ty, tx + 1, ty + thumbH, UiTheme.subtleBorder());
            g.fill(tx + thumbW - 1, ty, tx + thumbW, ty + thumbH, UiTheme.subtleBorder());
        } else {
            UiTheme.drawBorderedBox(g, tx, ty, thumbW, thumbH, UiTheme.progressTrack(), UiTheme.subtleBorder());
            g.centeredText(mc.font, Component.literal("..."), tx + thumbW / 2, ty + thumbH / 2 - 4, UiTheme.textMuted());
        }

        // Status badge (Now Playing / Paused) + LIVE tag
        Component statusBadge = active.isPaused()
                ? Component.translatable("gui.cinemamod.v2.paused_badge")
                : Component.translatable("gui.cinemamod.v2.nowplaying");
        int badgeColor = active.isPaused() ? 0xFFF59E0B : UiTheme.accent();
        g.text(mc.font, statusBadge, contentX, y + 6, badgeColor, false);

        if (!info.getPoster().isEmpty()) {
            int badgeW = mc.font.width(statusBadge);
            String by = " • " + Component.translatable("gui.cinemamod.v2.by", info.getPoster()).getString();
            int avail = Math.max(20, contentW - badgeW - (info.isLivestream() ? 42 : 4));
            g.text(mc.font, trimToWidth(mc, by, avail), contentX + badgeW, y + 6, UiTheme.textMuted(), false);
        }

        if (info.isLivestream()) {
            Component live = Component.translatable("gui.cinemamod.v2.live");
            int lw = mc.font.width(live);
            int lx = x + w - 10 - lw;
            g.fill(lx - 4, y + 4, lx + lw + 4, y + 15, UiTheme.accent());
            g.text(mc.font, live, lx, y + 6, 0xFFFFFFFF, false);
        }

        // Video Title
        String title = trimToWidth(mc, info.getTitle(), contentW);
        g.text(mc.font, title, contentX, y + 19, UiTheme.textPrimary(), false);

        // Interactive Seek Bar (above the control buttons)
        int barY = y + h - 36;
        int barH = 6;
        if (!info.isLivestream() && info.getDurationSeconds() > 0) {
            long dur = info.getDurationSeconds();
            long shownSec = draggingSeekBar ? dragPreviewSeconds : active.getElapsedSeconds();
            shownSec = Math.max(0L, Math.min(dur, shownSec));
            float progress = Math.max(0f, Math.min(1f, (float) shownSec / (float) dur));

            String timeStr = formatTime(shownSec) + " / " + formatTime(dur);
            int timeW = mc.font.width(timeStr);
            int barW = Math.max(50, contentW - timeW - 8);

            seekBarX = contentX;
            seekBarY = barY;
            seekBarW = barW;
            seekBarH = barH;
            seekBarVisible = true;

            boolean owned = OwnedVideoTracker.isOwnedByLocalPlayer(info);
            boolean hovered = (draggingSeekBar && owned) || isInSeekBar(mouseX, mouseY);
            g.fill(seekBarX, seekBarY, seekBarX + seekBarW, seekBarY + seekBarH, UiTheme.progressTrack());

            int filledW = Math.round(seekBarW * progress);
            if (filledW > 0) {
                g.fill(seekBarX, seekBarY, seekBarX + filledW, seekBarY + seekBarH, UiTheme.accent());
            }

            // Draggable knob handle only when player owns this video
            if (owned) {
                int knobX = seekBarX + filledW;
                int knobHalf = hovered ? 4 : 3;
                int knobTop = seekBarY - (hovered ? 3 : 2);
                int knobBottom = seekBarY + seekBarH + (hovered ? 3 : 2);
                g.fill(knobX - knobHalf, knobTop, knobX + knobHalf, knobBottom, 0xFFFFFFFF);
                g.fill(knobX - knobHalf + 1, knobTop + 1, knobX + knobHalf - 1, knobBottom - 1, UiTheme.accent());
            }

            g.text(mc.font, timeStr, seekBarX + seekBarW + 6, seekBarY - 1,
                    draggingSeekBar ? UiTheme.textPrimary() : UiTheme.textMuted(), false);

            if (hovered && !draggingSeekBar) {
                if (owned) {
                    long hoverSec = mouseXToSeconds(mouseX);
                    g.setTooltipForNextFrame(mc.font,
                            Component.translatable("gui.cinemamod.v2.seek_tooltip", formatTime(hoverSec)),
                            mouseX, mouseY);
                } else {
                    g.setTooltipForNextFrame(mc.font,
                            Component.translatable("gui.cinemamod.v2.seek_owner_only"),
                            mouseX, mouseY);
                }
            }
        } else {
            seekBarVisible = false;
            g.fill(contentX, barY, contentX + contentW, barY + 4, UiTheme.accentSoft());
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
        draggingSeekBar = false;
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
