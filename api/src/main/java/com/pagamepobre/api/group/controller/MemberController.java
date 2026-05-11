package com.pagamepobre.api.group.controller;

import com.pagamepobre.api.group.dto.AddGhostMemberRequest;
import com.pagamepobre.api.group.dto.AddedGhostMemberResponse;
import com.pagamepobre.api.group.dto.MemberRosterResponse;
import com.pagamepobre.api.group.dto.MemberStatusResponse;
import com.pagamepobre.api.group.dto.PendingMembersResponse;
import com.pagamepobre.api.group.service.MembershipService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/members")
public class MemberController {

    private final MembershipService membershipService;

    public MemberController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    // TODO(story-6.2): rate limit — read policy
    @GetMapping
    public ResponseEntity<MemberRosterResponse> getMembers(
            @PathVariable UUID groupId,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        MemberRosterResponse response = membershipService.listRoster(groupId, requesterId);
        return ResponseEntity.ok(response);
    }

    // TODO(story-6.2): rate limit — read policy
    @GetMapping("/pending")
    public ResponseEntity<PendingMembersResponse> getPending(
            @PathVariable UUID groupId,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        PendingMembersResponse response = membershipService.listPending(groupId, requesterId);
        return ResponseEntity.ok(response);
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping("/{memberId}/approve")
    public ResponseEntity<MemberStatusResponse> approve(
            @PathVariable UUID groupId,
            @PathVariable UUID memberId,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        MemberStatusResponse response = membershipService.approve(groupId, memberId, requesterId);
        return ResponseEntity.ok(response);
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping
    public ResponseEntity<AddedGhostMemberResponse> addGhostMember(
            @PathVariable UUID groupId,
            @Valid @RequestBody AddGhostMemberRequest request,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        AddedGhostMemberResponse response = membershipService.addGhostMember(
            groupId, requesterId, request.displayName());
        return ResponseEntity.status(201).body(response);
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @DeleteMapping("/{memberId}")
    public ResponseEntity<Void> decline(
            @PathVariable UUID groupId,
            @PathVariable UUID memberId,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        membershipService.decline(groupId, memberId, requesterId);
        return ResponseEntity.noContent().build();
    }
}
