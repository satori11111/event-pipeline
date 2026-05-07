package com.example.eventapi.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "app")
public class SeededUsersProperties {

    @Valid
    private List<SeededUser> users = new ArrayList<>();

    public List<SeededUser> getUsers() { return users; }
    public void setUsers(List<SeededUser> users) { this.users = users; }

    public static class SeededUser {
        @NotBlank
        private String username;

        /** Plaintext password — encoded at startup. Use only for local dev. */
        private String password;

        /** Pre-computed BCrypt hash. Preferred for non-dev environments. */
        private String passwordHash;

        @NotEmpty
        private List<String> roles = new ArrayList<>();

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }

        public String getPasswordHash() { return passwordHash; }
        public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
    }
}
