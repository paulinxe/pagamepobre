package com.pagamepobre.api.group.model;

import java.time.Instant;
import java.util.UUID;

public record InviteToken(UUID id, UUID groupId, String token, Instant createdAt) {}
