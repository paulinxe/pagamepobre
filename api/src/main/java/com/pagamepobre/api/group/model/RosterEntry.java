package com.pagamepobre.api.group.model;

import java.time.Instant;
import java.util.UUID;

public record RosterEntry(UUID userId, String displayName, Instant joinedAt) {}
