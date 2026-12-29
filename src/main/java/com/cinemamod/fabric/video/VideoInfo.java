package com.cinemamod.fabric.video;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.service.VideoServiceManager;
import net.minecraft.network.FriendlyByteBuf;
import org.apache.commons.lang3.time.DurationFormatUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class VideoInfo implements FriendlyByteBufSerializable<VideoInfo> {

    private VideoService videoService;
    private String rawServiceName;
    private String id;
    private String title;
    private String poster;
    private String thumbnailUrl;
    private long durationSeconds;

    public VideoInfo(VideoService videoService, String id) {
        this.videoService = videoService;
        this.rawServiceName = videoService != null ? videoService.getName() : null;
        this.id = id;
    }

    public VideoInfo() {
    }

    public VideoService getVideoService() {
        return videoService;
    }

    @Nullable
    public String getRawServiceName() {
        if (rawServiceName != null) {
            return rawServiceName;
        }
        return videoService != null ? videoService.getName() : null;
    }

    public boolean resolveService(@Nullable VideoServiceManager mgr) {
        if (mgr == null) {
            return false;
        }
        String serviceName = getRawServiceName();
        if (serviceName == null || serviceName.isBlank()) {
            return videoService != null;
        }
        VideoService resolved = mgr.getByName(serviceName);
        if (resolved != null) {
            this.videoService = resolved;
            return true;
        }
        return false;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTitleShort() {
        String safeTitle = getTitle();
        if (safeTitle.length() > 23) {
            return safeTitle.substring(0, 20) + "...";
        } else {
            return safeTitle;
        }
    }

    public String getPoster() {
        return poster != null ? poster : "";
    }

    public void setPoster(String poster) {
        this.poster = poster;
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public void setThumbnailUrl(@Nullable String thumbnailUrl) {
        this.thumbnailUrl = thumbnailUrl;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(long durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public String getDurationString() {
        long totalDurationMillis = durationSeconds * 1000L;
        String totalDurationFormatted = DurationFormatUtils.formatDuration(totalDurationMillis, "H:mm:ss");
        return reduceFormattedDuration(totalDurationFormatted);
    }

    private static String reduceFormattedDuration(String formatted) {
        String[] split = formatted.split(":");
        if (!split[0].equals("0")) {
            return formatted;
        } else {
            return split[1] + ":" + split[2];
        }
    }

    public boolean isLivestream() {
        return durationSeconds == 0;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof VideoInfo videoInfo)) {
            return false;
        }
        return Objects.equals(videoService, videoInfo.videoService) && Objects.equals(id, videoInfo.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(videoService, id);
    }

    @Override
    public VideoInfo fromBytes(FriendlyByteBuf buf) {
        fromBytesPreservingUnresolved(buf);
        return videoService != null ? this : null;
    }

    public VideoInfo fromBytesPreservingUnresolved(FriendlyByteBuf buf) {
        String serviceName = buf.readUtf(32767);
        rawServiceName = serviceName;
        CinemaModClient client = CinemaModClient.getInstance();
        VideoServiceManager mgr = client != null ? client.getVideoServiceManager() : null;
        videoService = mgr != null ? mgr.getByName(serviceName) : null;
        if (videoService == null) {
            CinemaMod.LOGGER.warning("[CinemaMod] VideoService '" + serviceName + "'를 찾을 수 없음. SERVICES 패킷이 아직 처리되지 않았을 수 있습니다.");
        }
        id = buf.readUtf(32767);
        title = buf.readUtf(32767);
        poster = buf.readUtf(32767);
        thumbnailUrl = buf.readUtf(32767);
        durationSeconds = buf.readLong();
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        String serviceName = videoService != null
                ? videoService.getName()
                : (rawServiceName != null ? rawServiceName : "");
        buf.writeUtf(serviceName);
        buf.writeUtf(id);
        buf.writeUtf(getTitle());
        buf.writeUtf(getPoster());
        buf.writeUtf(thumbnailUrl != null ? thumbnailUrl : "");
        buf.writeLong(durationSeconds);
    }

}
