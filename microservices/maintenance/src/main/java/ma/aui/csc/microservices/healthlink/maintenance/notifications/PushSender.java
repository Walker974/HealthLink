package ma.aui.csc.microservices.healthlink.maintenance.notifications;

public interface PushSender {
    enum Result { SENT, INVALID_TOKEN, RETRY, PERMANENT_FAILURE }
    boolean ready();
    Result send(String token, String recipient, String eventId);
}
