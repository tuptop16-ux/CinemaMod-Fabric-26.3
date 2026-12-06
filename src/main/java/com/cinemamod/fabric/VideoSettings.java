package com.cinemamod.fabric;

import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

public class VideoSettings {

    private static Path getSettingsPath() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve(CinemaMod.MODID)
                .resolve(CinemaMod.MODID + ".properties");
    }

    private float volume;
    private boolean muteWhenAltTabbed;
    private boolean hideCrosshair;
    private int browserResolution;
    private int browserRefreshRate;
    private boolean ambientEnabled;
    private float ambientIntensity;
    private float ambientSpread;
    private boolean ambientSidebars;

    public VideoSettings(float volume, boolean muteWhenAltTabbed, boolean hideCrosshair, int browserResolution, int browserRefreshRate) {
        this(volume, muteWhenAltTabbed, hideCrosshair, browserResolution, browserRefreshRate, true, 0.70f, 0.45f, true);
    }

    public VideoSettings(
            float volume,
            boolean muteWhenAltTabbed,
            boolean hideCrosshair,
            int browserResolution,
            int browserRefreshRate,
            boolean ambientEnabled,
            float ambientIntensity,
            float ambientSpread,
            boolean ambientSidebars
    ) {
        setVolume(volume);
        this.muteWhenAltTabbed = muteWhenAltTabbed;
        this.hideCrosshair = hideCrosshair;
        this.browserResolution = browserResolution;
        this.browserRefreshRate = browserRefreshRate;
        this.ambientEnabled = ambientEnabled;
        setAmbientIntensity(ambientIntensity);
        setAmbientSpread(ambientSpread);
        this.ambientSidebars = ambientSidebars;
    }

    public VideoSettings() {
        volume = 0.5f;
        muteWhenAltTabbed = true;
        hideCrosshair = true;
        browserResolution = 720;
        browserRefreshRate = 30;
        ambientEnabled = true;
        ambientIntensity = 0.70f;
        ambientSpread = 0.45f;
        ambientSidebars = true;
    }

    public float getVolume() {
        return volume;
    }

    public void setVolume(float volume) {
        this.volume = Math.max(0.0f, Math.min(1.0f, volume));
    }

    public boolean isMuteWhenAltTabbed() {
        return muteWhenAltTabbed;
    }

    public void setMuteWhenAltTabbed(boolean muteWhenAltTabbed) {
        this.muteWhenAltTabbed = muteWhenAltTabbed;
    }

    public boolean isHideCrosshair() {
        return hideCrosshair;
    }

    public void setHideCrosshair(boolean hideCrosshair) {
        this.hideCrosshair = hideCrosshair;
    }

    public int getBrowserResolution() {
        return browserResolution;
    }

    public void setNextBrowserResolution() {
        if (browserResolution <= 240) {
            browserResolution = 360;
        } else if (browserResolution <= 360) {
            browserResolution = 480;
        } else if (browserResolution <= 480) {
            browserResolution = 720;
        } else if (browserResolution <= 720) {
            browserResolution = 1080;
        } else {
            browserResolution = 240;
        }
    }

    public int getBrowserRefreshRate() {
        return browserRefreshRate;
    }

    public void setNextBrowserRefreshRate() {
        if (browserRefreshRate <= 24) {
            browserRefreshRate = 30;
        } else if (browserRefreshRate <= 30) {
            browserRefreshRate = 60;
        } else {
            browserRefreshRate = 24;
        }
    }

    public boolean isAmbientEnabled() {
        return ambientEnabled;
    }

    public void setAmbientEnabled(boolean ambientEnabled) {
        this.ambientEnabled = ambientEnabled;
    }

    public float getAmbientIntensity() {
        return ambientIntensity;
    }

    public void setAmbientIntensity(float ambientIntensity) {
        if (Float.isNaN(ambientIntensity)) {
            this.ambientIntensity = 0.70f;
            return;
        }
        this.ambientIntensity = Math.max(0.0f, Math.min(1.0f, ambientIntensity));
    }

    public float getAmbientSpread() {
        return ambientSpread;
    }

    public void setAmbientSpread(float ambientSpread) {
        if (Float.isNaN(ambientSpread)) {
            this.ambientSpread = 0.45f;
            return;
        }
        this.ambientSpread = Math.max(0.15f, Math.min(1.0f, ambientSpread));
    }

    public boolean isAmbientSidebars() {
        return ambientSidebars;
    }

    public void setAmbientSidebars(boolean ambientSidebars) {
        this.ambientSidebars = ambientSidebars;
    }

    public void saveAsync() {
        CompletableFuture.runAsync(() -> {
            try {
                save();
            } catch (IOException e) {
                CinemaMod.LOGGER.warning("Could not save video settings: " + e.getMessage());
            }
        });
    }

    public void save() throws IOException {
        File file = getSettingsPath().toFile();
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        if (!file.exists()) {
            file.createNewFile();
        }

        Properties properties = new Properties();
        properties.setProperty("volume", String.valueOf(volume));
        properties.setProperty("mute-while-alt-tabbed", String.valueOf(muteWhenAltTabbed));
        properties.setProperty("hide-crosshair-while-screen-loaded", String.valueOf(hideCrosshair));
        properties.setProperty("browser-resolution", String.valueOf(browserResolution));
        properties.setProperty("browser-refresh-rate", String.valueOf(browserRefreshRate));
        properties.setProperty("ambient-enabled", String.valueOf(ambientEnabled));
        properties.setProperty("ambient-intensity", String.valueOf(ambientIntensity));
        properties.setProperty("ambient-spread", String.valueOf(ambientSpread));
        properties.setProperty("ambient-sidebars", String.valueOf(ambientSidebars));

        try (FileOutputStream output = new FileOutputStream(file)) {
            properties.store(output, null);
        }
    }

    public void load() throws IOException {
        File file = getSettingsPath().toFile();
        if (!file.exists()) {
            save();
        }

        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(file)) {
            properties.load(input);
        }

        try {
            setVolume(Float.parseFloat(properties.getProperty("volume", "0.5")));
            muteWhenAltTabbed = Boolean.parseBoolean(properties.getProperty("mute-while-alt-tabbed", "true"));
            hideCrosshair = Boolean.parseBoolean(properties.getProperty("hide-crosshair-while-screen-loaded", "true"));
            browserResolution = Integer.parseInt(properties.getProperty("browser-resolution", "720"));
            browserRefreshRate = Integer.parseInt(properties.getProperty("browser-refresh-rate", "30"));
            ambientEnabled = Boolean.parseBoolean(properties.getProperty("ambient-enabled", "true"));
            setAmbientIntensity(Float.parseFloat(properties.getProperty("ambient-intensity", "0.70")));
            setAmbientSpread(Float.parseFloat(properties.getProperty("ambient-spread", "0.45")));
            ambientSidebars = Boolean.parseBoolean(properties.getProperty("ambient-sidebars", "true"));
        } catch (Exception e) {
            file.delete();
            save();
        }
    }

}
