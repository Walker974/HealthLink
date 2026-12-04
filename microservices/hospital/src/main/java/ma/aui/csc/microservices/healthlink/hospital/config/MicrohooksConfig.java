package ma.aui.csc.microservices.healthlink.hospital.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import io.microhooks.source.EventProducer;

/**
 * Makes Microhooks' EventProducer injectable (dependency injection), for USE CASE 3 of the article:
 * publishing an event by hand from inside a business method.
 *
 * Why @Lazy: Microhooks connects to Kafka only once Spring has fully started
 * (ApplicationReadyEvent). If the EventProducer were created earlier, it would have no Kafka
 * connection yet. @Lazy delays its creation until the first time a method uses it.
 */
@Configuration
public class MicrohooksConfig {

    @Bean
    @Lazy
    public EventProducer eventProducer() throws Exception {
        return new EventProducer();   // a wrapper around the Kafka producer that Microhooks loaded
    }
}
