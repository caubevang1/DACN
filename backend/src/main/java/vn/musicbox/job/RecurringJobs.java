package vn.musicbox.job;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import vn.musicbox.ingestion.worker.CrawlScheduler;

/**
 * Queues recurring jobs. Goes through the job queue (not run here) so runs show on the admin Jobs page;
 * the hourly dedup key keeps several workers from queuing the same run.
 */
@Configuration
@EnableScheduling
@Profile("worker")
@ConditionalOnProperty(name = "musicbox.worker.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringJobs {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH");
    private final JobQueue jobs;
    private final CrawlScheduler crawls;
    private final Clock clock;

    public RecurringJobs(JobQueue jobs, CrawlScheduler crawls, Clock clock) {
        this.jobs = jobs;
        this.crawls = crawls;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    void ownerFollowUp() {
        String hour = LocalDateTime.now(clock).format(HOUR);
        jobs.enqueue(JobTypes.OWNER_FOLLOW_UP, Map.of(), JobTypes.OWNER_FOLLOW_UP + ":" + hour);
    }

    /** One reused row instead of a row per minute; the poll loop picks it up within its interval. */
    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT1M")
    void bookingTick() {
        jobs.rearm(JobTypes.BOOKING_TICK);
    }

    /** Fanpage collection, twice a day (no-op without APIFY_TOKEN). */
    @Scheduled(cron = "${musicbox.crawl.cron:0 30 7,19 * * *}", zone = "Asia/Ho_Chi_Minh")
    void crawlFanpages() {
        crawls.queueAll(LocalDateTime.now(clock));
    }
}
