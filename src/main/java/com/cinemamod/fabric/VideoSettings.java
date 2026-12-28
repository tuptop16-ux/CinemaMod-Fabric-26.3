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

    public static final int[] RESOLUTIONS = {240, 360, 480, 720, 1080};
    public static final int[] REFRESH_RATES = {24, 30, 60};
    public static final int[] AUDIO_DISTANCES = {0, 32, 48, 64, 96, 128};
    public static final String[] BROWSER_LANGUAGES = {
            "ko-KR", "en-US", "ja-JP", "zh-CN", "zh-TW",
            "de-DE", "es-ES", "fr-FR", "pt-BR", "ru-RU"
    };
    public static final String[] UI_THEMES = {
            "teto", "obsidian", "neo", "peach", "emerald", "violet", "sakura", "light", "custom"
    };
    public static final String[] UI_FONT_STYLES = {
            "modern", "bold", "large", "vanilla"
    };
    public static final String[] UI_TEXT_MODES = {
            "auto", "custom"
    };

    public static Path getSettingsPath() {
        try {
            return FabricLoader.getInstance().getConfigDir()
                    .resolve(CinemaMod.MODID)
                    .resolve(CinemaMod.MODID + ".properties");
        } catch (Throwable ignored) {
            return Path.of("config", CinemaMod.MODID, CinemaMod.MODID + ".properties");
        }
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
    private boolean hardwareAcceleration;
    private boolean adguardDns;
    private boolean subtitlesEnabled;
    private String browserLanguage;
    private int maxAudioDistance;

    // Customizable UI theme & layout settings
    private String uiTheme;
    private int uiAccentColor;
    private int uiPanelBgColor;
    private float uiPanelAlpha;
    private boolean uiShowNowPlaying;
    private boolean uiCompactMode;
    private String uiFontStyle;
    private int uiCornerRadius;
    private String uiTextMode;
    private int uiTextColor;
    private float uiScaleWidth;
    private boolean uiAccentBar;
    private int uiOffsetX;
    private int uiOffsetY;
    private boolean checkUpdates;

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
        hardwareAcceleration = false;
        adguardDns = false;
        subtitlesEnabled = false;
        browserLanguage = "ko-KR";
        maxAudioDistance = 64;

        uiTheme = "teto";
        uiAccentColor = 0xE63956;
        uiPanelBgColor = 0x15131B;
        uiPanelAlpha = 0.90f;
        uiShowNowPlaying = true;
        uiCompactMode = false;
        uiFontStyle = "modern";
        uiCornerRadius = 8;
        uiTextMode = "auto";
        uiTextColor = 0xF5F6FA;
        uiScaleWidth = 1.0f;
        uiAccentBar = true;
        uiOffsetX = 0;
        uiOffsetY = 0;
        checkUpdates = true;
    }

    public float getVolume() {
        return volume;
    }

    public void setVolume(float volume) {
        if (Float.isNaN(volume)) {
            this.volume = 0.5f;
            return;
        }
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

    public void setBrowserResolution(int resolution) {
        for (int r : RESOLUTIONS) {
            if (r == resolution) {
                this.browserResolution = resolution;
                return;
            }
        }
        this.browserResolution = 720;
    }

    public void setNextBrowserResolution() {
        for (int i = 0; i < RESOLUTIONS.length; i++) {
            if (browserResolution <= RESOLUTIONS[i]) {
                browserResolution = RESOLUTIONS[(i + 1) % RESOLUTIONS.length];
                return;
            }
        }
        browserResolution = RESOLUTIONS[0];
    }

    public int getBrowserRefreshRate() {
        return browserRefreshRate;
    }

    public void setBrowserRefreshRate(int refreshRate) {
        for (int r : REFRESH_RATES) {
            if (r == refreshRate) {
                this.browserRefreshRate = refreshRate;
                return;
            }
        }
        this.browserRefreshRate = 30;
    }

    public void setNextBrowserRefreshRate() {
        for (int i = 0; i < REFRESH_RATES.length; i++) {
            if (browserRefreshRate <= REFRESH_RATES[i]) {
                browserRefreshRate = REFRESH_RATES[(i + 1) % REFRESH_RATES.length];
                return;
            }
        }
        browserRefreshRate = REFRESH_RATES[0];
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

    public boolean isHardwareAcceleration() {
        return hardwareAcceleration;
    }

    public void setHardwareAcceleration(boolean hardwareAcceleration) {
        this.hardwareAcceleration = hardwareAcceleration;
    }

    public boolean isAdguardDns() {
        return adguardDns;
    }

    public void setAdguardDns(boolean adguardDns) {
        this.adguardDns = adguardDns;
    }

    public boolean isSubtitlesEnabled() {
        return subtitlesEnabled;
    }

    public void setSubtitlesEnabled(boolean subtitlesEnabled) {
        this.subtitlesEnabled = subtitlesEnabled;
    }

    public String getBrowserLanguage() {
        return browserLanguage != null && !browserLanguage.isBlank() ? browserLanguage : "ko-KR";
    }

    public void setBrowserLanguage(String browserLanguage) {
        if (browserLanguage != null && !browserLanguage.isBlank()) {
            this.browserLanguage = browserLanguage.trim();
        }
    }

    public void setNextBrowserLanguage() {
        String current = getBrowserLanguage();
        for (int i = 0; i < BROWSER_LANGUAGES.length; i++) {
            if (BROWSER_LANGUAGES[i].equalsIgnoreCase(current)) {
                browserLanguage = BROWSER_LANGUAGES[(i + 1) % BROWSER_LANGUAGES.length];
                return;
            }
        }
        browserLanguage = BROWSER_LANGUAGES[0];
    }

    public int getMaxAudioDistance() {
        return maxAudioDistance;
    }

    public void setMaxAudioDistance(int maxAudioDistance) {
        this.maxAudioDistance = Math.max(0, Math.min(512, maxAudioDistance));
    }

    public void setNextMaxAudioDistance() {
        for (int i = 0; i < AUDIO_DISTANCES.length; i++) {
            if (maxAudioDistance <= AUDIO_DISTANCES[i]) {
                maxAudioDistance = AUDIO_DISTANCES[(i + 1) % AUDIO_DISTANCES.length];
                return;
            }
        }
        maxAudioDistance = AUDIO_DISTANCES[0];
    }

    public String getUiTheme() {
        return uiTheme != null ? uiTheme : "teto";
    }

    public void setUiTheme(String theme) {
        this.uiTheme = theme != null ? theme.toLowerCase() : "teto";
    }

    public static int presetAccentColor(String preset) {
        return switch (preset == null ? "teto" : preset.toLowerCase()) {
            case "teto" -> 0xE63956;
            case "obsidian" -> 0xE2E8F0;
            case "neo" -> 0x3B82F6;
            case "peach" -> 0xD95F28;
            case "emerald" -> 0x10B981;
            case "violet" -> 0x9B5DE5;
            case "sakura" -> 0xEC6B9E;
            case "light" -> 0x2563EB;
            default -> 0xE63956;
        };
    }

    public static int presetBgColor(String preset) {
        return switch (preset == null ? "teto" : preset.toLowerCase()) {
            case "teto" -> 0x15131B;
            case "obsidian" -> 0x0C0E13;
            case "neo" -> 0x0F172A;
            case "peach" -> 0xF5C68C;
            case "emerald" -> 0x0E1A16;
            case "violet" -> 0x161124;
            case "sakura" -> 0xFFF0F5;
            case "light" -> 0xF1F5F9;
            default -> 0x15131B;
        };
    }

    public static float presetAlpha(String preset) {
        return switch (preset == null ? "teto" : preset.toLowerCase()) {
            case "obsidian" -> 0.92f;
            case "peach" -> 0.86f;
            case "sakura" -> 0.88f;
            case "light" -> 0.92f;
            default -> 0.90f;
        };
    }

    public void applyUiThemePreset(String preset) {
        String key = preset == null ? "teto" : preset.toLowerCase();
        boolean known = false;
        for (String t : UI_THEMES) {
            if (t.equals(key) && !t.equals("custom")) {
                known = true;
                break;
            }
        }
        if (known) {
            this.uiTheme = key;
            this.uiAccentColor = presetAccentColor(key);
            this.uiPanelBgColor = presetBgColor(key);
            this.uiPanelAlpha = presetAlpha(key);
            this.uiTextMode = "auto";
        } else {
            this.uiTheme = "custom";
        }
    }

    public void setNextUiThemePreset() {
        String cur = getUiTheme();
        int idx = 0;
        for (int i = 0; i < UI_THEMES.length; i++) {
            if (UI_THEMES[i].equalsIgnoreCase(cur)) {
                idx = i;
                break;
            }
        }
        int nextIdx = (idx + 1) % (UI_THEMES.length - 1);
        applyUiThemePreset(UI_THEMES[nextIdx]);
    }

    public int getUiAccentColor() {
        return uiAccentColor & 0xFFFFFF;
    }

    public void setUiAccentColor(int rgb) {
        this.uiAccentColor = rgb & 0xFFFFFF;
    }

    public int getUiPanelBgColor() {
        return uiPanelBgColor & 0xFFFFFF;
    }

    public void setUiPanelBgColor(int rgb) {
        this.uiPanelBgColor = rgb & 0xFFFFFF;
    }

    public float getUiPanelAlpha() {
        return uiPanelAlpha;
    }

    public void setUiPanelAlpha(float alpha) {
        if (Float.isNaN(alpha)) {
            this.uiPanelAlpha = 0.90f;
            return;
        }
        this.uiPanelAlpha = Math.max(0.25f, Math.min(1.0f, alpha));
    }

    public boolean isUiShowNowPlaying() {
        return uiShowNowPlaying;
    }

    public void setUiShowNowPlaying(boolean uiShowNowPlaying) {
        this.uiShowNowPlaying = uiShowNowPlaying;
    }

    public boolean isUiCompactMode() {
        return uiCompactMode;
    }

    public void setUiCompactMode(boolean uiCompactMode) {
        this.uiCompactMode = uiCompactMode;
    }

    public String getUiFontStyle() {
        if (uiFontStyle == null) return "modern";
        for (String f : UI_FONT_STYLES) {
            if (f.equalsIgnoreCase(uiFontStyle)) return f;
        }
        return "modern";
    }

    public void setUiFontStyle(String style) {
        if (style != null) {
            for (String f : UI_FONT_STYLES) {
                if (f.equalsIgnoreCase(style.trim())) {
                    this.uiFontStyle = f;
                    return;
                }
            }
        }
        this.uiFontStyle = "modern";
    }

    public void setNextUiFontStyle() {
        String cur = getUiFontStyle();
        for (int i = 0; i < UI_FONT_STYLES.length; i++) {
            if (UI_FONT_STYLES[i].equalsIgnoreCase(cur)) {
                uiFontStyle = UI_FONT_STYLES[(i + 1) % UI_FONT_STYLES.length];
                return;
            }
        }
        uiFontStyle = UI_FONT_STYLES[0];
    }

    public int getUiCornerRadius() {
        return Math.max(0, Math.min(12, uiCornerRadius));
    }

    public void setUiCornerRadius(int radius) {
        this.uiCornerRadius = Math.max(0, Math.min(12, radius));
    }

    public String getUiTextMode() {
        return "custom".equalsIgnoreCase(uiTextMode) ? "custom" : "auto";
    }

    public void setUiTextMode(String mode) {
        this.uiTextMode = "custom".equalsIgnoreCase(mode) ? "custom" : "auto";
    }

    public int getUiTextColor() {
        return uiTextColor & 0xFFFFFF;
    }

    public void setUiTextColor(int rgb) {
        this.uiTextColor = rgb & 0xFFFFFF;
    }

    public float getUiScaleWidth() {
        return Math.max(0.85f, Math.min(1.15f, uiScaleWidth));
    }

    public void setUiScaleWidth(float scale) {
        if (Float.isNaN(scale)) {
            this.uiScaleWidth = 1.0f;
            return;
        }
        this.uiScaleWidth = Math.max(0.85f, Math.min(1.15f, scale));
    }

    public boolean isUiAccentBar() {
        return uiAccentBar;
    }

    public void setUiAccentBar(boolean uiAccentBar) {
        this.uiAccentBar = uiAccentBar;
    }

    public int getUiOffsetX() {
        return uiOffsetX;
    }

    public void setUiOffsetX(int uiOffsetX) {
        this.uiOffsetX = uiOffsetX;
    }

    public int getUiOffsetY() {
        return uiOffsetY;
    }

    public void setUiOffsetY(int uiOffsetY) {
        this.uiOffsetY = uiOffsetY;
    }

    public boolean isCheckUpdates() {
        return checkUpdates;
    }

    public void setCheckUpdates(boolean checkUpdates) {
        this.checkUpdates = checkUpdates;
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

    public synchronized void save() throws IOException {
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
        properties.setProperty("hardware-acceleration", String.valueOf(hardwareAcceleration));
        properties.setProperty("adguard-dns", String.valueOf(adguardDns));
        properties.setProperty("subtitles-enabled", String.valueOf(subtitlesEnabled));
        properties.setProperty("browser-language", getBrowserLanguage());
        properties.setProperty("max-audio-distance", String.valueOf(maxAudioDistance));
        properties.setProperty("ui-theme", getUiTheme());
        properties.setProperty("ui-accent-color", String.format("%06X", getUiAccentColor()));
        properties.setProperty("ui-panel-bg-color", String.format("%06X", getUiPanelBgColor()));
        properties.setProperty("ui-panel-alpha", String.valueOf(uiPanelAlpha));
        properties.setProperty("ui-show-now-playing", String.valueOf(uiShowNowPlaying));
        properties.setProperty("ui-compact-mode", String.valueOf(uiCompactMode));
        properties.setProperty("ui-font-style", getUiFontStyle());
        properties.setProperty("ui-corner-radius", String.valueOf(getUiCornerRadius()));
        properties.setProperty("ui-text-mode", getUiTextMode());
        properties.setProperty("ui-text-color", String.format("%06X", getUiTextColor()));
        properties.setProperty("ui-scale-width", String.valueOf(getUiScaleWidth()));
        properties.setProperty("ui-accent-bar", String.valueOf(uiAccentBar));
        properties.setProperty("ui-offset-x", String.valueOf(uiOffsetX));
        properties.setProperty("ui-offset-y", String.valueOf(uiOffsetY));
        properties.setProperty("check-updates", String.valueOf(checkUpdates));

        try (FileOutputStream output = new FileOutputStream(file)) {
            properties.store(output, null);
        }
    }

    public synchronized void load() throws IOException {
        File file = getSettingsPath().toFile();
        if (!file.exists()) {
            save();
            return;
        }

        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(file)) {
            properties.load(input);
        }

        try {
            setVolume(Float.parseFloat(properties.getProperty("volume", "0.5")));
            muteWhenAltTabbed = Boolean.parseBoolean(properties.getProperty("mute-while-alt-tabbed", "true"));
            hideCrosshair = Boolean.parseBoolean(properties.getProperty("hide-crosshair-while-screen-loaded", "true"));
            setBrowserResolution(Integer.parseInt(properties.getProperty("browser-resolution", "720")));
            setBrowserRefreshRate(Integer.parseInt(properties.getProperty("browser-refresh-rate", "30")));
            ambientEnabled = Boolean.parseBoolean(properties.getProperty("ambient-enabled", "true"));
            setAmbientIntensity(Float.parseFloat(properties.getProperty("ambient-intensity", "0.70")));
            setAmbientSpread(Float.parseFloat(properties.getProperty("ambient-spread", "0.45")));
            ambientSidebars = Boolean.parseBoolean(properties.getProperty("ambient-sidebars", "true"));
            hardwareAcceleration = Boolean.parseBoolean(properties.getProperty("hardware-acceleration", "false"));
            adguardDns = Boolean.parseBoolean(properties.getProperty("adguard-dns", "false"));
            subtitlesEnabled = Boolean.parseBoolean(properties.getProperty("subtitles-enabled", "false"));
            setBrowserLanguage(properties.getProperty("browser-language", "ko-KR"));
            setMaxAudioDistance(Integer.parseInt(properties.getProperty("max-audio-distance", "64")));
            setUiTheme(properties.getProperty("ui-theme", "teto"));
            setUiAccentColor(parseHexColor(properties.getProperty("ui-accent-color", "E63956"), 0xE63956));
            setUiPanelBgColor(parseHexColor(properties.getProperty("ui-panel-bg-color", "15131B"), 0x15131B));
            setUiPanelAlpha(Float.parseFloat(properties.getProperty("ui-panel-alpha", "0.90")));
            uiShowNowPlaying = Boolean.parseBoolean(properties.getProperty("ui-show-now-playing", "true"));
            uiCompactMode = Boolean.parseBoolean(properties.getProperty("ui-compact-mode", "false"));
            setUiFontStyle(properties.getProperty("ui-font-style", "modern"));
            setUiCornerRadius(Integer.parseInt(properties.getProperty("ui-corner-radius", "8")));
            setUiTextMode(properties.getProperty("ui-text-mode", "auto"));
            setUiTextColor(parseHexColor(properties.getProperty("ui-text-color", "F5F6FA"), 0xF5F6FA));
            setUiScaleWidth(Float.parseFloat(properties.getProperty("ui-scale-width", "1.0")));
            uiAccentBar = Boolean.parseBoolean(properties.getProperty("ui-accent-bar", "true"));
            uiOffsetX = Integer.parseInt(properties.getProperty("ui-offset-x", "0"));
            uiOffsetY = Integer.parseInt(properties.getProperty("ui-offset-y", "0"));
            checkUpdates = Boolean.parseBoolean(properties.getProperty("check-updates", "true"));
        } catch (Exception e) {
            CinemaMod.LOGGER.warning("Failed to parse some video settings, keeping defaults: " + e.getMessage());
            save();
        }
    }

    private static int parseHexColor(String raw, int fallback) {
        if (raw == null) return fallback;
        String clean = raw.trim().replace("#", "");
        try {
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static VideoSettings loadEarlyForCef() {
        VideoSettings s = new VideoSettings();
        File file = getSettingsPath().toFile();
        if (!file.exists()) {
            return s;
        }
        Properties p = new Properties();
        try (FileInputStream in = new FileInputStream(file)) {
            p.load(in);
            s.hardwareAcceleration = Boolean.parseBoolean(p.getProperty("hardware-acceleration", "false"));
            s.adguardDns = Boolean.parseBoolean(p.getProperty("adguard-dns", "false"));
            s.setBrowserLanguage(p.getProperty("browser-language", "ko-KR"));
        } catch (Exception ignored) {
        }
        return s;
    }

}
