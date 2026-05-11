package com.pagamepobre.api.group.model;

import java.util.List;
import java.util.UUID;

public record InvitePreview(UUID groupId, String groupName, List<GhostMember> unlinkedMembers) {}
