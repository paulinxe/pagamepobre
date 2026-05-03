package com.pagamepobre.api.group.model;

import java.time.Instant;
import java.util.UUID;

public record GroupMember(UUID id, UUID groupId, UUID userId, String status, String displayName, Instant joinedAt) {}
