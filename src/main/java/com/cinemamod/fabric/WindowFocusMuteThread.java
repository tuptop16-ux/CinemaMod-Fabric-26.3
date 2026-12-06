package com.cinemamod.fabric;

import com.cinemamod.fabric.screen.Screen;
import net.minecraft.client.Minecraft;

public class WindowFocusMuteThread extends Thread {

    private boolean previousState = true;

    public WindowFocusMuteThread() {
        setDaemon(true);
        setName("window-focus-cef-mute-thread");
    }

    @Override
    public void run() {
        while (true) {
            try {
                Minecraft client = Minecraft.getInstance();
                CinemaModClient modClient = CinemaModClient.getInstance();
                if (client != null && modClient != null && modClient.getVideoSettings() != null) {
                    if (modClient.getVideoSettings().isMuteWhenAltTabbed()) {
                        boolean active = client.isWindowActive();
                        if (active && !previousState) {
                            float vol = modClient.getVideoSettings().getVolume();
                            for (Screen screen : modClient.getScreenManager().getScreens()) {
                                if (!screen.isMuted()) {
                                    screen.setVideoVolume(vol);
                                }
                            }
                        } else if (!active && previousState) {
                            for (Screen screen : modClient.getScreenManager().getScreens()) {
                                screen.setVideoVolume(0f);
                            }
                        }
                        previousState = active;
                    }
                }
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception ignored) {
                // Keep thread alive cleanly
            }
        }
    }

}
