package com.example.eventapi.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;

import java.io.IOException;

public final class ErrorResponseWriter {

    private ErrorResponseWriter() {}

    public static void write(HttpServletRequest req, HttpServletResponse res,
                             int status, String error, String message,
                             ObjectMapper objectMapper) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(res.getWriter(),
                ApiError.of(status, error, message, req.getRequestURI()));
    }
}
