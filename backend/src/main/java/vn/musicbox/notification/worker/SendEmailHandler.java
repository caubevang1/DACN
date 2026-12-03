package vn.musicbox.notification.worker;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;

/**
 * Emails a notification (audit trail channel). Result goes to {@code channel_status.email}:
 * SENT, FAILED, or SKIPPED when SMTP is not configured. Payload: {@code {"notificationId": ...}}.
 */
@Component
@Profile("worker")
public class SendEmailHandler implements JobHandler {

    private static final Map<String, String> SUBJECTS = Map.of(
            "CHANGES_TO_CONFIRM", "Có thay đổi chờ bạn xác nhận",
            "NEW_BOOKING", "Có đơn đặt phòng mới",
            "BOOKING_REMINDER", "Nhắc lịch đặt phòng",
            "BOOKING_CONFIRMED", "Đơn đặt phòng đã được xác nhận",
            "BOOKING_CANCELLED", "Đơn đặt phòng đã bị hủy");

    private final JdbcClient jdbc;
    private final ObjectProvider<JavaMailSender> mailer;
    private final String host;
    private final String from;
    private final String publicUrl;

    public SendEmailHandler(JdbcClient jdbc, ObjectProvider<JavaMailSender> mailer,
            @Value("${spring.mail.host:}") String host,
            @Value("${musicbox.mail.from:no-reply@musicbox.local}") String from,
            @Value("${musicbox.public-url:http://localhost:3000}") String publicUrl) {
        this.jdbc = jdbc;
        this.mailer = mailer;
        this.host = host;
        this.from = from;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    @Override
    public String type() {
        return JobTypes.SEND_EMAIL;
    }

    record Mail(long id, String type, String content, String link, String email, String name) {
    }

    @Override
    public void handle(Job job) {
        Mail mail = jdbc.sql("""
                SELECT n.id, n.type, n.content, n.link, u.email, u.display_name
                FROM notifications n JOIN users u ON u.id = n.user_id
                WHERE n.id = ?
                """)
                .param(job.longParam("notificationId"))
                .query((rs, i) -> new Mail(rs.getLong("id"), rs.getString("type"), rs.getString("content"),
                        rs.getString("link"), rs.getString("email"), rs.getString("display_name")))
                .optional()
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy thông báo"));
        JavaMailSender sender = mailer.getIfAvailable();
        if (!StringUtils.hasText(host) || sender == null) {
            status(mail.id(), "SKIPPED");
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(mail.email());
        message.setSubject("[Music Box Hà Nội] " + SUBJECTS.getOrDefault(mail.type(), "Thông báo mới"));
        message.setText("Chào " + mail.name() + ",\n\n" + mail.content() + "\n\n"
                + "Xem chi tiết: " + publicUrl + (mail.link() != null ? mail.link() : "/notifications") + "\n");
        try {
            sender.send(message);
        } catch (MailException e) {
            status(mail.id(), "FAILED");
            throw JobFailedException.retryable("Gửi email lỗi: " + e.getMessage(), e);
        }
        status(mail.id(), "SENT");
    }

    private void status(long id, String value) {
        jdbc.sql("UPDATE notifications SET channel_status = channel_status || jsonb_build_object('email', ?) WHERE id = ?")
                .params(value, id).update();
    }
}
