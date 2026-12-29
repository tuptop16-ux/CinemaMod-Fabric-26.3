package com.cinemamod.fabric;

/**
 * Legacy focus-mute polling thread kept as a no-op stub for binary compatibility.
 * Window focus transitions are now tracked tick-synchronously in CinemaModClient
 * via ClientTickEvents.START_CLIENT_TICK -> ScreenManager.onWindowFocusChanged(boolean).
 */
public class WindowFocusMuteThread extends Thread {

    public WindowFocusMuteThread() {
        setDaemon(true);
        setName("window-focus-cef-mute-thread");
    }

    @Override
    public void run() {
        // Intentionally no-op: replaced by tick-based window focus tracking in CinemaModClient.
    }

}
