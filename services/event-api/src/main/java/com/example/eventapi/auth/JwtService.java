package com.example.eventapi.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final int MIN_SECRET_BYTES = 32;

    private final JwtProperties properties;
    private SecretKey signingKey;
    private JwtParser parser;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void initKey() {
        byte[] secretBytes = properties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT secret must be at least " + MIN_SECRET_BYTES + " bytes (was " + secretBytes.length + ")");
        }
        try {
            this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        } catch (WeakKeyException e) {
            throw new IllegalStateException("JWT secret rejected as too weak for HS256", e);
        }
        // verifyWith() pins the algorithm family — defeats alg=none and HS/RS confusion.
        this.parser = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(properties.getIssuer())
                .clockSkewSeconds(properties.getClockSkew().toSeconds())
                .build();
        log.info("JWT signing key initialised (HS256, {} bytes)", secretBytes.length);
    }

    public IssuedToken issue(String username, Set<String> roles) {
        Instant now = Instant.now();
        Instant expires = now.plus(properties.getAccessTokenTtl());
        String token = Jwts.builder()
                .issuer(properties.getIssuer())
                .subject(username)
                .claim("roles", List.copyOf(roles))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expires))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, expires);
    }

    public Claims parse(String token) {
        return parser.parseSignedClaims(token).getPayload();
    }

    public record IssuedToken(String token, Instant expiresAt) {}
}
