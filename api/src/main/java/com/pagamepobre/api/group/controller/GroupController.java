package com.pagamepobre.api.group.controller;

import com.pagamepobre.api.group.dto.CreateGroupRequest;
import com.pagamepobre.api.group.dto.GroupResponse;
import com.pagamepobre.api.group.service.CreateGroup;
import com.pagamepobre.api.group.service.GetGroup;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups")
public class GroupController {

    private final CreateGroup createGroup;
    private final GetGroup getGroup;

    public GroupController(CreateGroup createGroup, GetGroup getGroup) {
        this.createGroup = createGroup;
        this.getGroup = getGroup;
    }

    // TODO(story-6.2): rate limit
    @PostMapping
    public ResponseEntity<GroupResponse> create(@Valid @RequestBody CreateGroupRequest request) {
        UUID userId = UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
        GroupResponse response = createGroup.execute(request, userId);
        return ResponseEntity.status(201).body(response);
    }

    @GetMapping("/{groupId}")
    public ResponseEntity<GroupResponse> get(@PathVariable UUID groupId) {
        UUID requesterId = UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
        GroupResponse response = getGroup.execute(groupId, requesterId);
        return ResponseEntity.ok(response);
    }
}
