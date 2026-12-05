package vn.musicbox.notification.channel;

import java.security.Security;

import org.apache.http.HttpResponse;
import org.apache.http.util.EntityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Urgency;

/** Web Push with VAPID (web-push library, aes128gcm payload encryption). */
@Component
@Profile("worker")
public class WebPushGateway implements PushGateway {

    /** Booking notices are stale after a day. */
    private static final int TTL_SECONDS = 24 * 60 * 60;
    private static final Logger log = LoggerFactory.getLogger(WebPushGateway.class);

    private final PushService push;

    public WebPushGateway(@Value("${musicbox.push.public-key:}") String publicKey,
            @Value("${musicbox.push.private-key:}") String privateKey,
            @Value("${musicbox.push.subject:mailto:admin@example.com}") String subject) throws Exception {
        if (!StringUtils.hasText(publicKey) || !StringUtils.hasText(privateKey)) {
            log.info("Web Push off: VAPID_PUBLIC_KEY / VAPID_PRIVATE_KEY not set");
            this.push = null;
            return;
        }
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        this.push = new PushService(publicKey.trim(), privateKey.trim(), subject);
    }

    @Override
    public boolean configured() {
        return push != null;
    }

    @Override
    public int send(Subscription s, byte[] payload) throws Exception {
        Notification notification = Notification.builder()
                .endpoint(s.endpoint())
                .userPublicKey(s.p256dh())
                .userAuth(s.auth())
                .payload(payload)
                .ttl(TTL_SECONDS)
                .urgency(Urgency.HIGH)
                .build();
        HttpResponse response = push.send(notification, Encoding.AES128GCM);
        if (response.getEntity() != null) {
            EntityUtils.consumeQuietly(response.getEntity());
        }
        return response.getStatusLine().getStatusCode();
    }
}
