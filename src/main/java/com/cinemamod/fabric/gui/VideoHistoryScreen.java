package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.gui.widget.VideoHistoryListWidget;
import com.cinemamod.fabric.gui.widget.VideoListWidget;
import com.cinemamod.fabric.video.list.VideoList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;

public class VideoHistoryScreen extends Screen {

    private static final Identifier PANEL_BACKGROUND = Identifier.withDefaultNamespace("social_interactions/background");
    private static final Component SEARCH_TEXT = Component.translatable("gui.socialInteractions.search_hint")
            .withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY);

    private EditBox searchBox;
    private VideoListWidget videoListWidget;
    private String currentSearch = "";

    public VideoHistoryScreen() {
        super(Component.translatable("gui.cinemamod.history.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        String prev = searchBox != null ? searchBox.getValue() : "";
        searchBox = new EditBox(mc.font, panelLeft() + 28, 78, 196, 16, SEARCH_TEXT);
        searchBox.setMaxLength(32);
        searchBox.setBordered(false);
        searchBox.setVisible(true);
        searchBox.setTextColor(0xFFFFFFFF);
        searchBox.setValue(prev);
        searchBox.setResponder(this::onSearchChange);
        addRenderableWidget(searchBox);

        VideoList videoList = CinemaModClient.getInstance().getVideoListManager().getHistory();
        int listHeight = Math.max(48, this.panelBodyRows() * 16 - 16);
        videoListWidget = new VideoHistoryListWidget(videoList, mc, panelLeft() + 9, 98, 224, listHeight, 19);
        addRenderableWidget(videoListWidget);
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
        int panelH = this.panelBodyRows() * 16 + 16;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL_BACKGROUND, panelX, 64, 236, panelH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Minecraft mc = Minecraft.getInstance();
        graphics.centeredText(mc.font, this.title, this.width / 2, 54, 0xFFFFFFFF);
        if (!searchBox.isFocused() && searchBox.getValue().isEmpty()) {
            graphics.text(mc.font, SEARCH_TEXT, searchBox.getX(), searchBox.getY(), 0xFFFFFFFF, false);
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
    public boolean keyPressed(KeyEvent event) {
        if (!searchBox.isFocused() && Minecraft.getInstance().options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

}
