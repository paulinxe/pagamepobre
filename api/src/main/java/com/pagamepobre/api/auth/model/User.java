package com.pagamepobre.api.auth.model;

import java.time.Instant;
import java.util.UUID;

public record User(UUID id, String passwordHash, Instant createdAt) {}
