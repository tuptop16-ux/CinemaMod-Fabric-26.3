package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * CinemaMod volume slider reused in Minecraft's native Music & Sound Options screen
 * and inside CinemaMod's own dashboard / settings UI.
 */
public class CinemaVolumeSlider extends AbstractSliderButton {

    public static final int DEFAULT_WIDTH = 150;
    public static final int DEFAULT_HEIGHT = 20;

    public CinemaVolumeSlider(int x, int y, int width, int height) {
        super(x, y, width, height, labelFor(currentVolume()), currentVolume());
    }

    private static float currentVolume() {
        CinemaModClient client = CinemaModClient.getInstance();
        if (client != null && client.getVideoSettings() != null) {
            return client.getVideoSettings().getVolume();
        }
        return 0.5f;
    }

    private static Component labelFor(float vol) {
        return Component.translatable("gui.cinemamod.settings.volume", Math.round(vol * 100f));
    }

    @Override
    protected void updateMessage() {
        setMessage(labelFor((float) this.value));
    }

    @Override
    protected void applyValue() {
        CinemaModClient client = CinemaModClient.getInstance();
        if (client == null || client.getVideoSettings() == null) {
            return;
        }
        VideoSettings settings = client.getVideoSettings();
        float vol = (float) this.value;
        settings.setVolume(vol);
        if (client.getScreenManager() != null) {
            client.getScreenManager().applyVolumeToAll();
        }
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        super.onRelease(event);
        CinemaModClient client = CinemaModClient.getInstance();
        if (client != null && client.getVideoSettings() != null) {
            client.getVideoSettings().saveAsync();
        }
    }

}
