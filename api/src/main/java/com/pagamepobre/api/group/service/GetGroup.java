package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.group.dto.GroupResponse;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class GetGroup {

    private final GroupRepository groupRepository;

    public GetGroup(GroupRepository groupRepository) {
        this.groupRepository = groupRepository;
    }

    // 403-before-404 pattern: non-members always get 403, preventing group-id enumeration.
    public GroupResponse execute(UUID groupId, UUID requesterId) {
        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new AccessDeniedException("caller_not_group_member");
        }
        return groupRepository.findById(groupId)
            .map(g -> new GroupResponse(g.id().toString(), g.name(), g.createdAt().toString(), g.endsAt().toString()))
            .orElseThrow(() -> new NotFoundException("group_not_found"));
    }
}
