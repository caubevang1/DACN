package vn.musicbox.notification.channel;

/** Sends one encrypted Web Push message; swapped for a fake in tests. */
public interface PushGateway {

    record Subscription(long id, String endpoint, String p256dh, String auth) {
    }

    /** Whether VAPID keys are set. */
    boolean configured();

    /** HTTP status from the push service (201 = accepted, 404/410 = subscription gone). */
    int send(Subscription subscription, byte[] payload) throws Exception;
}
