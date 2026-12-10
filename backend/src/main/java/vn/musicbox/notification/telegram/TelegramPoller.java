package vn.musicbox.notification.telegram;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.notification.telegram.TelegramApi.Update;

/**
 * Receives the bot's messages by long polling getUpdates (no public HTTPS needed, unlike a webhook).
 * Runs on one virtual thread while the worker runs and a bot token is set.
 */
@Component
@Profile("worker")
@ConditionalOnProperty(name = "musicbox.worker.enabled", havingValue = "true", matchIfMissing = true)
public class TelegramPoller implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(TelegramPoller.class);
    private static final Duration BACKOFF = Duration.ofSeconds(5);

    private final TelegramApi telegram;
    private final TelegramLinker linker;
    private final int timeoutSeconds;
    private volatile Thread thread;
    private volatile boolean running;

    public TelegramPoller(TelegramApi telegram, TelegramLinker linker,
            @Value("${musicbox.telegram.poll-timeout:25s}") Duration pollTimeout) {
        this.telegram = telegram;
        this.linker = linker;
        this.timeoutSeconds = (int) pollTimeout.toSeconds();
    }

    @Override
    public void start() {
        if (!telegram.configured()) {
            log.info("Telegram off: TELEGRAM_BOT_TOKEN not set");
            return;
        }
        running = true;
        thread = Thread.ofVirtual().name("telegram-poller").start(this::loop);
        log.info("Telegram bot polling started");
    }

    @Override
    public void stop() {
        running = false;
        Thread t = thread;
        if (t != null) {
            t.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop() {
        long offset = 0;
        while (running) {
            try {
                List<Update> updates = telegram.getUpdates(offset, timeoutSeconds);
                for (Update u : updates) {
                    offset = Math.max(offset, u.updateId() + 1);
                    if (u.chatId() != 0) {
                        linker.handle(u.chatId(), u.username(), u.text()).ifPresent(reply -> reply(u.chatId(), reply));
                    }
                }
            } catch (RuntimeException e) {
                if (!running) {
                    return;
                }
                log.warn("Telegram polling failed: {}", e.getMessage());
                try {
                    Thread.sleep(BACKOFF);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private void reply(long chatId, String text) {
        try {
            telegram.sendMessage(chatId, text);
        } catch (RuntimeException e) {
            log.warn("Telegram reply failed: {}", e.getMessage());
        }
    }
}
