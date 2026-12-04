package ma.aui.csc.microservices.healthlink.map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the Public map service (a SINK microservice).
 * At startup, Microhooks reads its lookup tables, finds the two @Sink entities and their input
 * streams, and subscribes to them on Kafka. From then on, the copies update themselves.
 */
@SpringBootApplication
public class PublicMapServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PublicMapServiceApplication.class, args);
    }
}
