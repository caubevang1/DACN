package vn.musicbox.notification.controller;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.musicbox.notification.dto.NotificationDtos.NotificationPage;
import vn.musicbox.notification.repository.NotificationRepository;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;

/** The signed-in user's in-app notifications. */
@RestController
@RequestMapping("/api/me/notifications")
@Validated
public class NotificationController {

    private final NotificationRepository repo;
    private final Clock clock;

    public NotificationController(NotificationRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @GetMapping
    public NotificationPage list(@RequestParam(defaultValue = "30") @Min(1) @Max(100) int limit) {
        long user = CurrentUser.id();
        return new NotificationPage(repo.latest(user, limit), repo.unread(user));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> read(@PathVariable long id) {
        if (!repo.markRead(CurrentUser.id(), id, OffsetDateTime.now(clock))) {
            throw ApiException.notFound("NOTIFICATION_NOT_FOUND", "Không tìm thấy thông báo");
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public ResponseEntity<Void> readAll() {
        repo.markAllRead(CurrentUser.id(), OffsetDateTime.now(clock));
        return ResponseEntity.noContent().build();
    }
}
