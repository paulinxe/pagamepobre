package com.pagamepobre.api.group.dto;

import java.util.List;

public record InvitePreviewResponse(
    String groupId,
    String groupName,
    List<UnlinkedMemberResponse> unlinkedMembers
) {}
