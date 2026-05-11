package com.pagamepobre.api.group.service;

import com.pagamepobre.api.group.dto.GroupResponse;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class ListGroups {

    private final GroupRepository groupRepository;

    public ListGroups(GroupRepository groupRepository) {
        this.groupRepository = groupRepository;
    }

    public List<GroupResponse> execute(UUID userId) {
        return groupRepository.findAllByUserId(userId).stream()
            .map(g -> new GroupResponse(g.id().toString(), g.name(), g.createdAt().toString(), g.endsAt().toString()))
            .toList();
    }
}
