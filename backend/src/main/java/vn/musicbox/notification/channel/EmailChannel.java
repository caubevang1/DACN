package vn.musicbox.notification.channel;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Email over SMTP (the audit-trail channel), sent after the instant channels; SKIPPED when SMTP_HOST is empty. */
@Component
@Profile("worker")
@Order(3)
public class EmailChannel implements NotificationChannel {

    private final ObjectProvider<JavaMailSender> mailer;
    private final String host;
    private final String from;
    private final String publicUrl;

    public EmailChannel(ObjectProvider<JavaMailSender> mailer,
            @Value("${spring.mail.host:}") String host,
            @Value("${musicbox.mail.from:no-reply@musicbox.local}") String from,
            @Value("${musicbox.public-url:http://localhost:3000}") String publicUrl) {
        this.mailer = mailer;
        this.host = host;
        this.from = from;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    @Override
    public String name() {
        return "email";
    }

    @Override
    public String send(Delivery d) {
        JavaMailSender sender = mailer.getIfAvailable();
        if (!StringUtils.hasText(host) || sender == null) {
            return SKIPPED;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(d.email());
        message.setSubject("[Music Box Hà Nội] " + d.title());
        message.setText("Chào " + d.displayName() + ",\n\n" + d.content() + "\n\n"
                + "Xem chi tiết: " + publicUrl + (d.link() != null ? d.link() : "/notifications") + "\n");
        try {
            sender.send(message);
        } catch (MailException e) {
            throw new ChannelFailure("Gửi email lỗi: " + e.getMessage(), e);
        }
        return SENT;
    }
}
