package com.pagamepobre.api.group.model;

import java.time.Instant;
import java.util.UUID;

public record RosterEntry(UUID id, String displayName, Instant joinedAt) {}
