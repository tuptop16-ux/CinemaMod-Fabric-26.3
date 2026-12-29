package com.cinemamod.fabric;

import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.queue.VideoQueue;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PacketFramingAndPendingLoadTest {

    private static void writeVideoInfoPayload(
            FriendlyByteBuf buf,
            String serviceName,
            String id,
            String title,
            String poster,
            String thumbnailUrl,
            long durationSeconds
    ) {
        buf.writeUtf(serviceName);
        buf.writeUtf(id);
        buf.writeUtf(title);
        buf.writeUtf(poster);
        buf.writeUtf(thumbnailUrl);
        buf.writeLong(durationSeconds);
    }

    @Test
    void testFromBytesAdvancesReaderIndexPastUnregisteredService() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writeVideoInfoPayload(
                    buf,
                    "UNKNOWN_FUTURE_SVC",
                    "vid-999",
                    "Future Service Video",
                    "Tester",
                    "https://example.com/thumb.jpg",
                    321L
            );
            int expectedTrailingReaderIndex = buf.writerIndex();
            buf.writeInt(42);
            buf.writeBoolean(true);
            buf.writeLong(987654321L);

            VideoInfo parsed = new VideoInfo().fromBytes(buf);
            assertNull(parsed, "Unregistered service should cause VideoInfo.fromBytes to return null");
            assertEquals(expectedTrailingReaderIndex, buf.readerIndex(),
                    "readerIndex must advance exactly to trailing fields even when returning null");

            assertEquals(42, buf.readInt());
            assertTrue(buf.readBoolean());
            assertEquals(987654321L, buf.readLong());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void testPreservingUnresolvedAndDeferredResolveService() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writeVideoInfoPayload(
                    buf,
                    "UNKNOWN_FUTURE_SVC",
                    "abc-123",
                    "Deferred Title",
                    "PosterUser",
                    "https://example.com/poster.png",
                    600L
            );

            VideoInfo preserved = new VideoInfo().fromBytesPreservingUnresolved(buf);
            assertNotNull(preserved);
            assertNull(preserved.getVideoService());
            assertEquals("UNKNOWN_FUTURE_SVC", preserved.getRawServiceName());
            assertEquals("abc-123", preserved.getId());
            assertEquals("Deferred Title", preserved.getTitle());
            assertEquals("PosterUser", preserved.getPoster());
            assertEquals("https://example.com/poster.png", preserved.getThumbnailUrl());
            assertEquals(600L, preserved.getDurationSeconds());
            assertEquals(0, buf.readableBytes());

            VideoServiceManager mgr = new VideoServiceManager();
            assertFalse(mgr.isRegistered("UNKNOWN_FUTURE_SVC"));
            assertFalse(preserved.resolveService(mgr));
            assertNull(preserved.getVideoService());

            VideoService futureSvc = new VideoService(
                    "UNKNOWN_FUTURE_SVC",
                    "https://cdn.example.com/player.html",
                    "setVol(%d);",
                    "start('%s');",
                    "seek(%d);"
            );
            mgr.register(futureSvc);

            assertTrue(mgr.isRegistered("UNKNOWN_FUTURE_SVC"));
            assertFalse(mgr.isFallback(futureSvc));
            assertTrue(preserved.resolveService(mgr));
            assertSame(futureSvc, preserved.getVideoService());
        } finally {
            buf.release();
        }
    }

    @Test
    void testServiceManagerRegisteredAndFallbackDetection() {
        VideoServiceManager mgr = new VideoServiceManager();
        assertFalse(mgr.isRegistered("YOUTUBE"));
        assertFalse(mgr.isRegistered(null));
        assertFalse(mgr.isFallback(null));

        VideoService fallbackYt = mgr.getByName("YOUTUBE");
        assertNotNull(fallbackYt);
        assertFalse(mgr.isRegistered("YOUTUBE"));
        assertTrue(mgr.isFallback(fallbackYt));

        VideoService registeredYt = new VideoService(
                "YOUTUBE",
                "https://cinemamod.example.org/youtube.html",
                "th_volume(%d);",
                "th_video('%s', %b);",
                "th_seek(%d);"
        );
        mgr.register(registeredYt);

        assertTrue(mgr.isRegistered("YOUTUBE"));
        assertFalse(mgr.isFallback(registeredYt));
        assertSame(registeredYt, mgr.getByName("YOUTUBE"));
        assertTrue(mgr.isFallback(fallbackYt));
    }

    @Test
    void testVideoQueueFramingSafetyWithUnregisteredServices() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeInt(2);

            writeVideoInfoPayload(buf, "UNKNOWN_FUTURE_SVC", "id-1", "One", "A", "", 100L);
            buf.writeInt(5);
            buf.writeInt(1);
            buf.writeBoolean(true);

            writeVideoInfoPayload(buf, "ANOTHER_UNKNOWN_SVC", "id-2", "Two", "B", "https://t/2.jpg", 200L);
            buf.writeInt(-2);
            buf.writeInt(-1);
            buf.writeBoolean(false);

            buf.writeInt(0x13572468);

            VideoQueue queue = new VideoQueue().fromBytes(buf);
            assertNotNull(queue);
            assertTrue(queue.getVideos().isEmpty());
            assertEquals(0x13572468, buf.readInt(),
                    "VideoQueue.fromBytes must stay framed and leave trailing bytes intact");
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
