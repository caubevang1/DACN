package vn.musicbox.shared.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** System clock in Hanoi time. "Today", "open now" and event expiry use this bean, not the database now(), so tests can set the time. */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock(@Value("${musicbox.zone:Asia/Ho_Chi_Minh}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
