package ma.aui.csc.microservices.healthlink.maintenance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the Maintenance service (a CUSTOM SINK microservice).
 * It does not keep copies. It REACTS to the custom events on "hospital-service-Alerts".
 */
@SpringBootApplication
public class MaintenanceServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MaintenanceServiceApplication.class, args);
    }
}
