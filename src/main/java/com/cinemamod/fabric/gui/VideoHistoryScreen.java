package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.gui.modern.ModernButton;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.gui.modern.ModernTextField;
import com.cinemamod.fabric.gui.widget.VideoHistoryListWidget;
import com.cinemamod.fabric.gui.widget.VideoListWidget;
import com.cinemamod.fabric.video.list.VideoList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Modern glassmorphism Video History screen replacing legacy vanilla social_interactions panel.
 */
public class VideoHistoryScreen extends Screen {

    @Nullable
    private final Screen parent;

    private ModernTextField searchBox;
    private VideoListWidget videoListWidget;
    private String currentSearch = "";

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int headerH = 30;
    private int listY;
    private int listH;

    public VideoHistoryScreen() {
        this(null);
    }

    public VideoHistoryScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.cinemamod.history.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        panelW = Math.max(180, Math.min(440, this.width - 16));
        panelH = Math.max(140, Math.min(312, this.height - 16));
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int pad = 12;

        // Close button
        addRenderableWidget(new ModernButton(panelX + panelW - pad - 22, panelY + 5, 22, 20, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        // Search input box
        String prev = searchBox != null ? searchBox.getValue() : "";
        int searchY = panelY + headerH + 8;
        searchBox = new ModernTextField(mc.font, panelX + pad, searchY, panelW - pad * 2, 22,
                Component.translatable("gui.cinemamod.history.search_hint"), ModernIcons.Icon.SEARCH);
        searchBox.setMaxLength(64);
        searchBox.setValue(prev);
        searchBox.setResponder(this::onSearchChange);
        addRenderableWidget(searchBox);

        // Scrollable video history list
        listY = searchY + 28;
        listH = Math.max(48, panelY + panelH - listY - 10);
        VideoList videoList = CinemaModClient.getInstance().getVideoListManager().getHistory();
        videoListWidget = new VideoHistoryListWidget(videoList, mc, panelX + pad, listY, panelW - pad * 2, listH, 28);
        if (!currentSearch.isEmpty()) {
            videoListWidget.setSearch(currentSearch);
        }
        addRenderableWidget(videoListWidget);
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

        int count = videoListWidget != null ? videoListWidget.children().size() : 0;
        String countStr = count + "";
        int pillW = Math.max(20, UiTheme.width(font, countStr) + 12);
        int pillX = panelX + 24 + UiTheme.widthBold(font, this.title.getString()) + 8;
        UiTheme.drawPill(graphics, pillX, panelY + 8, pillW, 14, UiTheme.accentSoft(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.35f));
        UiTheme.drawCenteredText(graphics, font, countStr, pillX + pillW / 2, panelY + 8 + UiTheme.textOffsetY(14), UiTheme.accentStrong());

        if (videoListWidget != null && videoListWidget.children().isEmpty()) {
            UiTheme.drawCenteredText(graphics, font,
                    Component.translatable("gui.cinemamod.history.empty"),
                    panelX + panelW / 2, listY + listH / 2 - 4, UiTheme.textMuted());
        }
    }

    private void onSearchChange(String newSearch) {
        String normalized = newSearch.toLowerCase(Locale.ROOT);
        if (!normalized.equals(this.currentSearch)) {
            this.currentSearch = normalized;
            if (videoListWidget != null) {
                videoListWidget.setSearch(normalized);
            }
        }
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (parent != null) {
            mc.gui.setScreen(parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if ((searchBox == null || !searchBox.isFocused()) && Minecraft.getInstance().options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

}
