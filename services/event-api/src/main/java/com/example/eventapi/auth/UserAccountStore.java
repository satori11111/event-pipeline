package com.example.eventapi.auth;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** In-memory user store; plaintext passwords are BCrypt-encoded at boot. */
@Component
public class UserAccountStore {

    private static final Logger log = LoggerFactory.getLogger(UserAccountStore.class);

    private final SeededUsersProperties properties;
    private final PasswordEncoder passwordEncoder;
    private final Map<String, UserAccount> accounts = new HashMap<>();

    public UserAccountStore(SeededUsersProperties properties, PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.passwordEncoder = passwordEncoder;
    }

    @PostConstruct
    void seed() {
        for (SeededUsersProperties.SeededUser user : properties.getUsers()) {
            String username = user.getUsername();
            String hash = resolveHash(user);
            Set<String> roles = new LinkedHashSet<>(user.getRoles());
            accounts.put(username, new UserAccount(username, hash, roles));
        }
        log.info("Seeded {} user account(s): {}", accounts.size(), accounts.keySet());
        if (accounts.isEmpty()) {
            log.warn("No users configured — /auth/login will reject every request");
        }
    }

    private String resolveHash(SeededUsersProperties.SeededUser user) {
        boolean hasPlain = user.getPassword() != null && !user.getPassword().isBlank();
        boolean hasHash = user.getPasswordHash() != null && !user.getPasswordHash().isBlank();
        if (hasPlain == hasHash) {
            throw new IllegalStateException(
                    "User '" + user.getUsername() + "' must have exactly one of password / password-hash");
        }
        if (hasHash) {
            return user.getPasswordHash();
        }
        return passwordEncoder.encode(user.getPassword());
    }

    public Optional<UserAccount> findByUsername(String username) {
        return Optional.ofNullable(accounts.get(username));
    }
}
