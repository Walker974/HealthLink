package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class FirebaseConfig {
    @Bean(destroyMethod = "delete")
    @ConditionalOnProperty(name = "healthlink.notifications.enabled", havingValue = "true")
    FirebaseApp firebaseApp(@Value("${healthlink.notifications.credentials-path}") String credentials,
                            @Value("${healthlink.notifications.project-id}") String projectId) throws IOException {
        if (projectId.isBlank()) throw new IllegalStateException("FIREBASE_PROJECT_ID is required when notifications are enabled");
        try (var input = Files.newInputStream(Path.of(credentials))) {
            return FirebaseApp.initializeApp(FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(input)).setProjectId(projectId)
                    .setConnectTimeout(5000).setReadTimeout(10000).build(), "healthlink-maintenance");
        }
    }

    @Bean
    @ConditionalOnProperty(name = "healthlink.notifications.enabled", havingValue = "true")
    FirebaseMessaging firebaseMessaging(FirebaseApp app) { return FirebaseMessaging.getInstance(app); }
}
