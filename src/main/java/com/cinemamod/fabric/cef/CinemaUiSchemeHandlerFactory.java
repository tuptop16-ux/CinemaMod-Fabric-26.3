package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefCallback;
import org.cef.callback.CefResourceReadCallback;
import org.cef.callback.CefSchemeHandlerFactory;
import org.cef.handler.CefResourceHandler;
import org.cef.handler.CefResourceHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.misc.IntRef;
import org.cef.misc.StringRef;
import org.cef.network.CefRequest;
import org.cef.network.CefResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Serves bundled CinemaMod HTML5 UI assets (`assets/cinemamod/ui/*`) and maps
 * `fonts/pretendard_*.ttf` to `assets/cinemamod/font/pretendard_*.ttf` with zero duplication.
 *
 * Primary transport: custom CEF scheme `cinemamod://ui/...`.
 * Fallback transport: loopback-only HTTP server on 127.0.0.1:0 guarded by a random token.
 */
public final class CinemaUiSchemeHandlerFactory implements CefSchemeHandlerFactory {

    public static final String SCHEME = "cinemamod";
    public static final String DOMAIN = "ui";
    public static final String BASE_URL = SCHEME + "://" + DOMAIN + "/index.html";

    private static HttpServer loopbackServer;
    private static String loopbackBaseUrl;

    @Override
    public CefResourceHandler create(CefBrowser browser, CefFrame frame, String schemeName, CefRequest request) {
        String url = request != null ? request.getURL() : "";
        String relPath = extractRelativePath(url);
        byte[] bytes = loadAssetBytes(relPath);
        String mime = guessMimeType(relPath);
        return new StaticResourceHandler(bytes, mime, relPath);
    }

    public static synchronized String ensureLoopbackServer() throws IOException {
        if (loopbackServer != null && loopbackBaseUrl != null) {
            return loopbackBaseUrl;
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        String prefix = "/" + token + "/";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(prefix, (HttpExchange exchange) -> handleHttp(exchange, prefix));
        server.setExecutor(null);
        server.start();
        loopbackServer = server;
        loopbackBaseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + prefix + "index.html";
        CinemaMod.LOGGER.info("[CinemaMod] UI loopback HTTP fallback started at " + loopbackBaseUrl);
        return loopbackBaseUrl;
    }

    public static synchronized void stopLoopbackServer() {
        if (loopbackServer != null) {
            try {
                loopbackServer.stop(0);
            } catch (Throwable ignored) {
            }
            loopbackServer = null;
            loopbackBaseUrl = null;
        }
    }

    private static void handleHttp(HttpExchange exchange, String prefix) throws IOException {
        try {
            String rawPath = exchange.getRequestURI().getPath();
            String rel = rawPath.startsWith(prefix) ? rawPath.substring(prefix.length()) : rawPath;
            rel = sanitizePath(rel);
            byte[] data = loadAssetBytes(rel);
            if (data == null) {
                byte[] notFound = "Not Found".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
                exchange.sendResponseHeaders(404, notFound.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(notFound);
                }
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", guessMimeType(rel));
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Cache-Control", cacheHeaderFor(rel));
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(data);
            }
        } finally {
            exchange.close();
        }
    }

    private static String extractRelativePath(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) {
            return "index.html";
        }
        try {
            URI uri = URI.create(rawUrl);
            String path = uri.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                return "index.html";
            }
            return sanitizePath(path);
        } catch (IllegalArgumentException ignored) {
            int idx = rawUrl.indexOf("://");
            String rest = idx >= 0 ? rawUrl.substring(idx + 3) : rawUrl;
            int slash = rest.indexOf('/');
            String path = slash >= 0 ? rest.substring(slash) : "index.html";
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            int hash = path.indexOf('#');
            if (hash >= 0) path = path.substring(0, hash);
            return sanitizePath(path);
        }
    }

    private static String sanitizePath(String path) {
        String p = path.replace('\\', '/');
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        if (p.isEmpty()) {
            return "index.html";
        }
        if (p.contains("..")) {
            return "index.html";
        }
        return p;
    }

    private static byte[] loadAssetBytes(String relPath) {
        String safe = sanitizePath(relPath);
        ClassLoader cl = CinemaUiSchemeHandlerFactory.class.getClassLoader();
        // Map fonts/pretendard_*.ttf directly to existing assets/cinemamod/font/pretendard_*.ttf
        String resourcePath;
        if (safe.startsWith("fonts/")) {
            resourcePath = "assets/cinemamod/font/" + safe.substring("fonts/".length());
        } else {
            resourcePath = "assets/cinemamod/ui/" + safe;
        }
        try (InputStream in = cl.getResourceAsStream(resourcePath)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (IOException e) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed reading UI asset " + resourcePath + ": " + e.getMessage());
        }
        // Fallback: allow assets/cinemamod/ui/fonts/* if present
        if (safe.startsWith("fonts/")) {
            try (InputStream in = cl.getResourceAsStream("assets/cinemamod/ui/" + safe)) {
                if (in != null) {
                    return in.readAllBytes();
                }
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static String guessMimeType(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        return "application/octet-stream";
    }

    private static String cacheHeaderFor(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ttf") || lower.endsWith(".woff2") || lower.endsWith(".woff")) {
            return "public, max-age=86400";
        }
        return "no-cache";
    }

    private static final class StaticResourceHandler extends CefResourceHandlerAdapter {
        private final byte[] data;
        private final String mimeType;
        private final String relPath;
        private int offset;

        private StaticResourceHandler(byte[] data, String mimeType, String relPath) {
            this.data = data;
            this.mimeType = mimeType;
            this.relPath = relPath;
        }

        @Override
        public boolean processRequest(CefRequest request, CefCallback callback) {
            offset = 0;
            if (callback != null) {
                callback.Continue();
            }
            return true;
        }

        @Override
        public boolean open(CefRequest request, BoolRef handleRequest, CefCallback callback) {
            offset = 0;
            if (handleRequest != null) {
                handleRequest.set(true);
            }
            if (callback != null) {
                callback.Continue();
            }
            return true;
        }

        @Override
        public void getResponseHeaders(CefResponse response, IntRef responseLength, StringRef redirectUrl) {
            if (data == null) {
                response.setStatus(404);
                response.setStatusText("Not Found");
                response.setMimeType("text/plain");
                responseLength.set(0);
                return;
            }
            String baseMime = mimeType;
            int semi = baseMime.indexOf(';');
            if (semi >= 0) {
                baseMime = baseMime.substring(0, semi).trim();
            }
            response.setStatus(200);
            response.setStatusText("OK");
            response.setMimeType(baseMime);
            response.setHeaderByName("Access-Control-Allow-Origin", "*", true);
            response.setHeaderByName("Cache-Control", cacheHeaderFor(relPath), true);
            if (mimeType.contains("charset")) {
                response.setHeaderByName("Content-Type", mimeType, true);
            }
            responseLength.set(data.length);
        }

        @Override
        public boolean readResponse(byte[] dataOut, int bytesToRead, IntRef bytesRead, CefCallback callback) {
            if (data == null || offset >= data.length) {
                bytesRead.set(0);
                return false;
            }
            int chunk = Math.min(bytesToRead, data.length - offset);
            System.arraycopy(data, offset, dataOut, 0, chunk);
            offset += chunk;
            bytesRead.set(chunk);
            return true;
        }

        @Override
        public boolean read(byte[] dataOut, int bytesToRead, IntRef bytesRead, CefResourceReadCallback callback) {
            if (data == null || offset >= data.length) {
                bytesRead.set(0);
                return false;
            }
            int chunk = Math.min(bytesToRead, data.length - offset);
            System.arraycopy(data, offset, dataOut, 0, chunk);
            offset += chunk;
            bytesRead.set(chunk);
            return chunk > 0;
        }

        @Override
        public void cancel() {
        }
    }

}
