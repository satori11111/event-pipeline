package com.example.eventapi.auth;

import java.util.Set;

public record UserAccount(String username, String passwordHash, Set<String> roles) {}
