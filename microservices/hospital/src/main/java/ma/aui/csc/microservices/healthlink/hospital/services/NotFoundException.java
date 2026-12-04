package ma.aui.csc.microservices.healthlink.hospital.services;

/** Thrown when an id does not exist. Turned into HTTP 404 by ApiExceptionHandler. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
