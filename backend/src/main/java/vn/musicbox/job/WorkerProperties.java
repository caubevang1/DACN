package vn.musicbox.job;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Cấu hình vòng lặp worker (profile worker). */
@ConfigurationProperties("musicbox.worker")
public record WorkerProperties(@DefaultValue("true") boolean enabled, @DefaultValue("2") int concurrency,
        @DefaultValue("15s") Duration pollInterval) {
}
