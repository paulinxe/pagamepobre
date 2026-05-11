package com.pagamepobre.api.group.controller;

import com.pagamepobre.api.group.dto.ClaimGhostMemberRequest;
import com.pagamepobre.api.group.dto.InvitePreviewResponse;
import com.pagamepobre.api.group.dto.JoinRequest;
import com.pagamepobre.api.group.dto.JoinResponse;
import com.pagamepobre.api.group.dto.UnlinkedMemberResponse;
import com.pagamepobre.api.group.model.InvitePreview;
import com.pagamepobre.api.group.service.InviteJoinService;
import com.pagamepobre.api.group.service.JoinResult;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invites")
public class InviteController {

    private final InviteJoinService inviteJoinService;

    public InviteController(InviteJoinService inviteJoinService) {
        this.inviteJoinService = inviteJoinService;
    }

    // TODO(story-6.2): rate limit — read policy
    @GetMapping("/{token}")
    public ResponseEntity<InvitePreviewResponse> getGroupPreview(
            @PathVariable String token) {
        InvitePreview preview = inviteJoinService.getGroupPreview(token);
        List<UnlinkedMemberResponse> unlinked = preview.unlinkedMembers().stream()
            .map(m -> new UnlinkedMemberResponse(m.id().toString(), m.displayName()))
            .toList();
        return ResponseEntity.ok(new InvitePreviewResponse(
            preview.groupId().toString(),
            preview.groupName(),
            unlinked
        ));
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping("/{token}/join")
    public ResponseEntity<JoinResponse> requestJoin(
            @PathVariable String token,
            @Valid @RequestBody JoinRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        JoinResult result = inviteJoinService.requestJoin(token, userId, request.displayName());

        JoinResponse response = new JoinResponse(result.status());
        if (result.isNew()) {
            return ResponseEntity.status(201).body(response);
        }
        return ResponseEntity.ok(response);
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping("/{token}/claim")
    public ResponseEntity<JoinResponse> claimGhostMember(
            @PathVariable String token,
            @Valid @RequestBody ClaimGhostMemberRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        UUID memberId = UUID.fromString(request.memberId());
        inviteJoinService.claimGhostMember(token, userId, memberId);
        return ResponseEntity.ok(new JoinResponse("approved"));
    }
}
