package com.cinemamod.fabric;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CinemaMod implements ModInitializer {

    public static final String MODID = "cinemamod";
    public static final CinemaLogger LOGGER = new CinemaLogger(LoggerFactory.getLogger(MODID));

    @Override
    public void onInitialize() {
    }

    /**
     * Lightweight SLF4J facade preserving JUL method names (warning/severe)
     * so all CinemaMod and JCEF diagnostics write directly to logs/latest.log.
     */
    public static final class CinemaLogger {

        private final Logger delegate;

        private CinemaLogger(Logger delegate) {
            this.delegate = delegate;
        }

        public void info(String msg) {
            delegate.info(msg);
        }

        public void warn(String msg) {
            delegate.warn(msg);
        }

        public void warning(String msg) {
            delegate.warn(msg);
        }

        public void error(String msg) {
            delegate.error(msg);
        }

        public void error(String msg, Throwable t) {
            delegate.error(msg, t);
        }

        public void severe(String msg) {
            delegate.error(msg);
        }

        public void debug(String msg) {
            delegate.debug(msg);
        }
    }

}
