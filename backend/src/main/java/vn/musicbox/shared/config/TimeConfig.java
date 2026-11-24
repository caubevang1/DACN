package vn.musicbox.shared.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Đồng hồ của hệ thống theo giờ Hà Nội. Mọi phép tính "hôm nay", "đang mở cửa", hạn sự kiện
 * lấy giờ từ bean này (không dùng now() của cơ sở dữ liệu) để kiểm thử đặt được thời điểm.
 */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock(@Value("${musicbox.zone:Asia/Ho_Chi_Minh}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
