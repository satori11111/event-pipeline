package com.example.eventapi;

import com.example.eventapi.auth.JwtProperties;
import com.example.eventapi.auth.SeededUsersProperties;
import com.example.eventapi.event.EventsProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;

// Auth flows through JwtAuthenticationFilter; exclude the in-memory user-details auto-config.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableCaching
@EnableConfigurationProperties({EventsProperties.class, JwtProperties.class, SeededUsersProperties.class})
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
