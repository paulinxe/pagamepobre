package com.pagamepobre.api.group.service;

import com.pagamepobre.api.group.dto.CreateGroupRequest;
import com.pagamepobre.api.group.dto.GroupResponse;
import com.pagamepobre.api.group.model.Group;
import com.pagamepobre.api.group.model.GroupMember;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class CreateGroup {

    private final GroupRepository groupRepository;

    public CreateGroup(GroupRepository groupRepository) {
        this.groupRepository = groupRepository;
    }

    @Transactional
    public GroupResponse execute(CreateGroupRequest request, UUID creatorUserId) {
        String name = request.name().trim();
        // Safety net: catches whitespace-padded names that slip past @Size (e.g. "  a  " → "a")
        if (name.length() < 2 || name.length() > 50) {
            throw new IllegalArgumentException("Group name must be between 2 and 50 characters after trimming");
        }

        Instant now = Instant.now();
        UUID groupId = UUID.randomUUID();

        groupRepository.create(new Group(groupId, name, now));
        groupRepository.addMember(new GroupMember(
            UUID.randomUUID(), groupId, creatorUserId, "approved", request.displayName().trim(), now
        ));

        return new GroupResponse(groupId.toString(), name, now.toString());
    }
}
