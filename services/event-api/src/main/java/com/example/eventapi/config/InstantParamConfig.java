package com.example.eventapi.config;

import com.example.eventapi.error.BadRequestException;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/** Accepts ISO-8601 with offset or local-time; Spring's default Instant parser only accepts `...Z`. */
@Configuration
public class InstantParamConfig implements WebMvcConfigurer {

    @Override
    public void addFormatters(@NonNull FormatterRegistry registry) {
        registry.addConverter(new StringToInstantConverter());
    }

    static class StringToInstantConverter implements Converter<String, Instant> {
        @Override
        public Instant convert(@NonNull String source) {
            String s = source.trim();
            if (s.isEmpty()) {
                throw new BadRequestException("Empty datetime parameter");
            }
            try {
                return Instant.parse(s);
            } catch (DateTimeParseException ignored) { }
            try {
                return OffsetDateTime.parse(s).toInstant();
            } catch (DateTimeParseException ignored) { }
            try {
                return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException e) {
                throw new BadRequestException("Invalid ISO-8601 datetime: " + source);
            }
        }
    }
}
