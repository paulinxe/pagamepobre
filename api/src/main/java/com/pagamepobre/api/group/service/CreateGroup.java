package com.pagamepobre.api.group.service;

import com.pagamepobre.api.group.dto.CreateGroupRequest;
import com.pagamepobre.api.group.dto.GroupResponse;
import com.pagamepobre.api.group.model.Group;
import com.pagamepobre.api.group.model.GroupMember;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class CreateGroup {

    private final GroupRepository groupRepository;
    private final Duration maxLifetime;

    public CreateGroup(
        GroupRepository groupRepository,
        @Value("${app.group.max-lifetime:P30D}") Duration maxLifetime
    ) {
        this.groupRepository = groupRepository;
        this.maxLifetime = maxLifetime;
    }

    @Transactional
    public GroupResponse execute(CreateGroupRequest request, UUID creatorUserId) {
        String name = request.name().trim();
        // Safety net: catches whitespace-padded names that slip past @Size (e.g. "  a  " → "a")
        if (name.length() < 2 || name.length() > 50) {
            throw new IllegalArgumentException("group_name_invalid_length");
        }

        Instant now = Instant.now();
        Instant endsAt = now.plus(maxLifetime);
        UUID groupId = UUID.randomUUID();

        groupRepository.create(new Group(groupId, name, now, endsAt));
        groupRepository.addMember(new GroupMember(
            UUID.randomUUID(), groupId, creatorUserId, "approved", request.displayName().trim(), now
        ));

        return new GroupResponse(groupId.toString(), name, now.toString(), endsAt.toString());
    }
}
