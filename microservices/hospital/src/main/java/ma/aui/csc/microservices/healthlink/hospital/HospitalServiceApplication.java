package ma.aui.csc.microservices.healthlink.hospital;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the Hospital service (the SOURCE microservice).
 *
 * Nothing Microhooks-specific is written here on purpose: at build time, the
 * Microhooks Builder finds @SpringBootApplication and adds
 * @Import(io.microhooks.containers.spring.Config.class) to this class.
 * That is how Microhooks "hooks itself" into Spring (Step 1 of the article's flow).
 */
@SpringBootApplication
public class HospitalServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(HospitalServiceApplication.class, args);
    }
}
