package com.cinemamod.fabric;

import com.cinemamod.fabric.gui.CinemaUiBridge;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class VideoSettingsAndBridgeTest {

    @Test
    void testLegacyV2634PropertiesMigration() {
        // Legacy v26.3.4 defaulted mute-while-alt-tabbed=true; migration must keep minimized/unfocused audio audible.
        Properties legacyMute = new Properties();
        legacyMute.setProperty("mute-while-alt-tabbed", "true");
        VideoSettings sMigrated = new VideoSettings();
        sMigrated.loadFromProperties(legacyMute);
        assertEquals("keep", sMigrated.getUnfocusedAudioMode());
        assertFalse(sMigrated.isMuteWhenAltTabbed());

        Properties legacyKeep = new Properties();
        legacyKeep.setProperty("mute-while-alt-tabbed", "false");
        VideoSettings sKeep = new VideoSettings();
        sKeep.loadFromProperties(legacyKeep);
        assertEquals("keep", sKeep.getUnfocusedAudioMode());
        assertFalse(sKeep.isMuteWhenAltTabbed());

        // Explicit modern unfocused-audio-mode is strictly respected.
        Properties modernMute = new Properties();
        modernMute.setProperty("mute-while-alt-tabbed", "false");
        modernMute.setProperty("unfocused-audio-mode", "mute");
        VideoSettings sExplicitMute = new VideoSettings();
        sExplicitMute.loadFromProperties(modernMute);
        assertEquals("mute", sExplicitMute.getUnfocusedAudioMode());
        assertTrue(sExplicitMute.isMuteWhenAltTabbed());

        Properties modern = new Properties();
        modern.setProperty("mute-while-alt-tabbed", "true");
        modern.setProperty("unfocused-audio-mode", "attenuate");
        VideoSettings sAttenuate = new VideoSettings();
        sAttenuate.loadFromProperties(modern);
        assertEquals("attenuate", sAttenuate.getUnfocusedAudioMode());
        assertFalse(sAttenuate.isMuteWhenAltTabbed());

        // Enabling backgroundPlayback unmutes "mute" -> "keep", while preserving "attenuate".
        sExplicitMute.setBackgroundPlayback(true);
        assertEquals("keep", sExplicitMute.getUnfocusedAudioMode());
        assertFalse(sExplicitMute.isMuteWhenAltTabbed());
        sAttenuate.setBackgroundPlayback(true);
        assertEquals("attenuate", sAttenuate.getUnfocusedAudioMode());
    }

    @Test
    void testNewBackgroundAndAudioSettingsRoundTrip() {
        VideoSettings original = new VideoSettings();
        original.setBackgroundPlayback(false);
        original.setUnfocusedAudioMode("attenuate");
        original.setUnfocusedVolumeScale(0.42f);
        original.setOutOfRangeMode("keep");
        original.setDistanceAudioAttenuation(true);
        original.setMaxBackgroundBrowsers(3);
        original.setBackgroundLowFpsMode(false);

        Properties props = original.toProperties();
        assertEquals("false", props.getProperty("background-playback"));
        assertEquals("attenuate", props.getProperty("unfocused-audio-mode"));
        assertEquals("0.42", props.getProperty("unfocused-volume-scale"));
        assertEquals("keep", props.getProperty("out-of-range-mode"));
        assertEquals("true", props.getProperty("distance-audio-attenuation"));
        assertEquals("3", props.getProperty("max-background-browsers"));
        assertEquals("false", props.getProperty("background-low-fps-mode"));

        VideoSettings reloaded = new VideoSettings();
        reloaded.loadFromProperties(props);
        assertFalse(reloaded.isBackgroundPlayback());
        assertEquals("attenuate", reloaded.getUnfocusedAudioMode());
        assertEquals(0.42f, reloaded.getUnfocusedVolumeScale(), 1e-5f);
        assertEquals("keep", reloaded.getOutOfRangeMode());
        assertTrue(reloaded.isDistanceAudioAttenuation());
        assertEquals(3, reloaded.getMaxBackgroundBrowsers());
        assertFalse(reloaded.isBackgroundLowFpsMode());
    }

    @Test
    void testSliderClampsAndNanDefense() {
        VideoSettings s = new VideoSettings();

        // uiCornerRadius: 0..20
        s.setUiCornerRadius(-5);
        assertEquals(0, s.getUiCornerRadius());
        s.setUiCornerRadius(99);
        assertEquals(20, s.getUiCornerRadius());
        s.setUiCornerRadius(14);
        assertEquals(14, s.getUiCornerRadius());

        // uiScaleWidth: 0.75..1.35 + NaN
        s.setUiScaleWidth(0.1f);
        assertEquals(0.75f, s.getUiScaleWidth(), 1e-5f);
        s.setUiScaleWidth(2.5f);
        assertEquals(1.35f, s.getUiScaleWidth(), 1e-5f);
        s.setUiScaleWidth(Float.NaN);
        assertEquals(1.0f, s.getUiScaleWidth(), 1e-5f);

        // ambientSpread: 0.15..1.0 + NaN
        s.setAmbientSpread(0.01f);
        assertEquals(0.15f, s.getAmbientSpread(), 1e-5f);
        s.setAmbientSpread(3.0f);
        assertEquals(1.0f, s.getAmbientSpread(), 1e-5f);
        s.setAmbientSpread(Float.NaN);
        assertEquals(0.45f, s.getAmbientSpread(), 1e-5f);

        // uiPanelAlpha: 0.25..1.0 + NaN
        s.setUiPanelAlpha(0.0f);
        assertEquals(0.25f, s.getUiPanelAlpha(), 1e-5f);
        s.setUiPanelAlpha(2.0f);
        assertEquals(1.0f, s.getUiPanelAlpha(), 1e-5f);
        s.setUiPanelAlpha(Float.NaN);
        assertEquals(0.90f, s.getUiPanelAlpha(), 1e-5f);

        // Additional NaN & range checks
        s.setVolume(Float.NaN);
        assertEquals(0.5f, s.getVolume(), 1e-5f);
        s.setUnfocusedVolumeScale(Float.NaN);
        assertEquals(0.35f, s.getUnfocusedVolumeScale(), 1e-5f);
        s.setMaxBackgroundBrowsers(-3);
        assertEquals(0, s.getMaxBackgroundBrowsers());
        s.setMaxBackgroundBrowsers(99);
        assertEquals(4, s.getMaxBackgroundBrowsers());
    }

    @Test
    void testCinemaUiBridgeNormalizeRouteAndFingerprint() throws Exception {
        Method normalizeRoute = CinemaUiBridge.class.getDeclaredMethod("normalizeRoute", String.class);
        normalizeRoute.setAccessible(true);

        assertEquals("queue", normalizeRoute.invoke(null, new Object[]{null}));
        assertEquals("queue", normalizeRoute.invoke(null, "unknown"));
        assertEquals("settings", normalizeRoute.invoke(null, "SETTINGS"));
        assertEquals("theme", normalizeRoute.invoke(null, "Theme"));
        assertEquals("history", normalizeRoute.invoke(null, "history"));

        CinemaUiBridge bridge = new CinemaUiBridge();
        Method computeFp = CinemaUiBridge.class.getDeclaredMethod("computeStateFingerprint", String.class);
        computeFp.setAccessible(true);

        String fpQueue = (String) computeFp.invoke(bridge, "queue");
        String fpSettings = (String) computeFp.invoke(bridge, "settings");
        assertNotNull(fpQueue);
        assertFalse(fpQueue.isBlank());
        assertNotEquals(fpQueue, fpSettings);
        assertEquals(fpQueue, computeFp.invoke(bridge, "queue"));
    }
}
