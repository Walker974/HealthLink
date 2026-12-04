package ma.aui.csc.microservices.healthlink.maintenance.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.microhooks.internal.Context;

/**
 * Makes Microhooks' custom sinks work with Spring, WITHOUT modifying the professor's framework.
 *
 * The problem (found by reading the framework's code):
 *   - Spring creates our EquipmentAlertHandler while the application is starting.
 *   - Its constructor (instrumented by the Builder) registers it with Microhooks' Context.
 *   - But Microhooks only loads its lookup tables later, when the application is READY.
 *     Registering before the tables are loaded fails, and without a registered sink
 *     Microhooks never starts listening to Kafka.
 *   (The professor's examples use Micronaut, which creates beans later, so they do not hit this.)
 *
 * The fix: a BeanFactoryPostProcessor is a Spring hook that runs BEFORE any bean is created.
 * We use it to load the lookup tables first. Microhooks loads them again when the application is
 * ready; loading twice is harmless (same tables).
 */
@Configuration
public class MicrohooksEarlyContextLoader {

    @Bean
    public static BeanFactoryPostProcessor loadMicrohooksContextBeforeBeans() {
        return beanFactory -> Context.load();
    }
}
