package com.youtubeclone.config;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.storage.ObjectStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Profile("seed")
public class DemoVideoSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoVideoSeeder.class);

    static final String DEMO_EMAIL = "demo@example.com";

    /** Стабильные id — повторный seed не дублирует записи. */
    private static final UUID DEMO_VIDEO_1_ID = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID DEMO_VIDEO_2_ID = UUID.fromString("a0000000-0000-4000-8000-000000000002");

    private static final String MP4 = "video/mp4";

    private final UserRepository userRepository;
    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final ObjectStorageService objectStorageService;

    public DemoVideoSeeder(
            UserRepository userRepository,
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            ObjectStorageService objectStorageService
    ) {
        this.userRepository = userRepository;
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.objectStorageService = objectStorageService;
    }

    @Transactional
    public void seed() {
        objectStorageService.ensureBucketExists();

        ChannelEntity channel = userRepository.findByEmailIgnoreCase(DEMO_EMAIL)
                .flatMap(user -> channelRepository.findByUserId(user.getId()))
                .orElse(null);
        if (channel == null) {
            log.warn("Demo channel not found — skip demo videos (run user seed first)");
            return;
        }

        List<DemoVideoSpec> specs = List.of(
                new DemoVideoSpec(
                        DEMO_VIDEO_1_ID,
                        "Добро пожаловать",
                        "Короткое демо-видео после деплоя — можно сразу смотреть, лайкать и комментировать.",
                        "seed/demo-1.mp4",
                        "seed/demo-1-thumb.jpg"
                ),
                new DemoVideoSpec(
                        DEMO_VIDEO_2_ID,
                        "Ещё одно демо",
                        "Второй ролик в ленте; загрузите свой MP4 через меню «Загрузка».",
                        "seed/demo-2.mp4",
                        "seed/demo-2-thumb.jpg"
                )
        );

        int created = 0;
        for (DemoVideoSpec spec : specs) {
            if (videoRepository.existsById(spec.videoId())) {
                continue;
            }
            seedOne(channel, spec);
            created++;
        }
        if (created > 0) {
            log.info("Demo videos seeded: {} READY on channel {}", created, channel.getSlug());
        } else {
            log.info("Demo videos already present — skipped");
        }
    }

    private void seedOne(ChannelEntity channel, DemoVideoSpec spec) {
        byte[] mp4 = readClasspath(spec.mp4Classpath());
        byte[] thumb = readClasspath(spec.thumbClasspath());

        String objectKey = ObjectStorageService.videoObjectKey(spec.videoId());
        String thumbKey = ObjectStorageService.thumbnailObjectKey(spec.videoId());

        objectStorageService.uploadBytes(objectKey, mp4, MP4);
        objectStorageService.uploadBytes(thumbKey, thumb, "image/jpeg");

        VideoEntity video = new VideoEntity();
        video.setId(spec.videoId());
        video.setChannelId(channel.getId());
        video.setTitle(spec.title());
        video.setDescription(spec.description());
        video.setVisibility("PUBLIC");
        video.setStatus("READY");
        video.setObjectKey(objectKey);
        video.setContentType(MP4);
        video.setSizeBytes((long) mp4.length);
        video.setThumbnailKey(thumbKey);
        video.setPublishedAt(Instant.now());
        videoRepository.save(video);
    }

    private static byte[] readClasspath(String classpath) {
        ClassPathResource resource = new ClassPathResource(classpath);
        try (InputStream in = resource.getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Seed resource missing: " + classpath, e);
        }
    }

    private record DemoVideoSpec(
            UUID videoId,
            String title,
            String description,
            String mp4Classpath,
            String thumbClasspath
    ) {
    }
}