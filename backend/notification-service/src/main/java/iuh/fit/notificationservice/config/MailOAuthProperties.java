package iuh.fit.notificationservice.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "mail.oauth")
public class MailOAuthProperties {
    private Gmail gmail = new Gmail();
    private Graph graph = new Graph();

    @Data
    public static class Gmail {
        private String clientId;
        private String clientSecret;
        private String redirectUri;
    }

    @Data
    public static class Graph {
        private String clientId;
        private String clientSecret;
        private String tenant = "common";
        private String redirectUri;
    }
}
