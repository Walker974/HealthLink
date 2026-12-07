package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import com.google.firebase.messaging.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class FcmPushSender implements PushSender {
    private final ObjectProvider<FirebaseMessaging> messaging;
    public FcmPushSender(ObjectProvider<FirebaseMessaging> messaging) { this.messaging = messaging; }
    @Override public boolean ready() { return messaging.getIfAvailable() != null; }
    @Override public Result send(String token, String recipient, String eventId) {
        var client = messaging.getIfAvailable();
        if (client == null) return Result.RETRY;
        try {
            // Data-only: the service worker checks its current owner before showing a generic alert.
            client.send(Message.builder().setToken(token)
                    .putData("recipient", recipient).putData("eventId", eventId).putData("url", "/workspace")
                    .setWebpushConfig(WebpushConfig.builder().putHeader("TTL", "300").putHeader("Urgency", "normal").build())
                    .build());
            return Result.SENT;
        } catch (FirebaseMessagingException failure) {
            var code = failure.getMessagingErrorCode();
            if (code == MessagingErrorCode.UNREGISTERED) return Result.INVALID_TOKEN;
            if (code == MessagingErrorCode.UNAVAILABLE || code == MessagingErrorCode.INTERNAL || code == MessagingErrorCode.QUOTA_EXCEEDED)
                return Result.RETRY;
            return Result.PERMANENT_FAILURE;
        }
    }
}
