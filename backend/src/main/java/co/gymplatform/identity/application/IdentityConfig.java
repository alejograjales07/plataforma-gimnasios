package co.gymplatform.identity.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ IdentityProperties.class, JwtProperties.class, LoginProperties.class })
public class IdentityConfig {
}
