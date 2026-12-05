package vn.musicbox.notification.worker;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.job.Job;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;

/** Email only, for {@code send_email} jobs queued before {@code send_notification} replaced them. */
@Component
@Profile("worker")
public class SendEmailHandler implements JobHandler {

    private final SendNotificationHandler notifications;

    public SendEmailHandler(SendNotificationHandler notifications) {
        this.notifications = notifications;
    }

    @Override
    public String type() {
        return JobTypes.SEND_EMAIL;
    }

    @Override
    public void handle(Job job) {
        notifications.deliver(job.longParam("notificationId"), c -> "email".equals(c.name()));
    }
}
