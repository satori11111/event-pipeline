package com.example.eventapi.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static JwtService newService(Duration ttl) {
        JwtProperties props = new JwtProperties();
        props.setSecret("test-secret-test-secret-test-secret-test-secret-32bytes");
        props.setIssuer("event-api");
        props.setAccessTokenTtl(ttl);
        props.setClockSkew(Duration.ZERO);
        JwtService service = new JwtService(props);
        service.initKey();
        return service;
    }

    @Test
    void issued_token_round_trips_with_subject_and_roles() {
        JwtService service = newService(Duration.ofHours(1));
        JwtService.IssuedToken issued = service.issue("alice", Set.of("USER"));
        Claims claims = service.parse(issued.token());

        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.get("roles", java.util.List.class)).containsExactly("USER");
        assertThat(claims.getIssuer()).isEqualTo("event-api");
        assertThat(issued.expiresAt()).isAfter(java.time.Instant.now());
    }

    @Test
    void rejects_short_secret_at_init() {
        JwtProperties props = new JwtProperties();
        props.setSecret("too-short");
        JwtService svc = new JwtService(props);
        assertThatThrownBy(svc::initKey).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejects_expired_token() throws InterruptedException {
        JwtService service = newService(Duration.ofMillis(50));
        JwtService.IssuedToken issued = service.issue("alice", Set.of("USER"));

        Thread.sleep(150);
        assertThatThrownBy(() -> service.parse(issued.token()))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void rejects_alg_none_token() {
        JwtService service = newService(Duration.ofHours(1));

        // Hand-craft a JWT with alg=none and an empty signature — the classic
        // CVE bait. jjwt's verifyWith() pins the algorithm; this must fail.
        String headerB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payloadB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"alice\",\"iss\":\"event-api\"}".getBytes(StandardCharsets.UTF_8));
        String tampered = headerB64 + "." + payloadB64 + ".";

        assertThatThrownBy(() -> service.parse(tampered))
                .isInstanceOfAny(MalformedJwtException.class, io.jsonwebtoken.security.SecurityException.class,
                        io.jsonwebtoken.UnsupportedJwtException.class);
    }

    @Test
    void rejects_token_signed_with_wrong_key() {
        JwtService service = newService(Duration.ofHours(1));

        String foreign = Jwts.builder()
                .issuer("event-api")
                .subject("attacker")
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "another-secret-another-secret-32bytes!".getBytes(StandardCharsets.UTF_8)),
                        Jwts.SIG.HS256)
                .compact();

        assertThatThrownBy(() -> service.parse(foreign))
                .isInstanceOf(io.jsonwebtoken.security.SignatureException.class);
    }
}
