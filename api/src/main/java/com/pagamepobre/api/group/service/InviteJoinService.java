package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.AlreadyMemberException;
import com.pagamepobre.api.exception.GhostMemberAlreadyClaimedException;
import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.exception.PendingJoinExistsException;
import com.pagamepobre.api.group.model.GhostMember;
import com.pagamepobre.api.group.model.InvitePreview;
import com.pagamepobre.api.group.repository.GroupRepository;
import com.pagamepobre.api.group.repository.InviteTokenRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class InviteJoinService {

    private final InviteTokenRepository inviteTokenRepository;
    private final GroupRepository groupRepository;

    public InviteJoinService(InviteTokenRepository inviteTokenRepository, GroupRepository groupRepository) {
        this.inviteTokenRepository = inviteTokenRepository;
        this.groupRepository = groupRepository;
    }

    public InvitePreview getGroupPreview(String token) {
        InvitePreview base = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("invite_token_not_found"));
        List<GhostMember> unlinked = groupRepository.findUnlinkedMembers(base.groupId())
            .stream()
            .map(e -> new GhostMember(e.id(), e.displayName()))
            .toList();
        return new InvitePreview(base.groupId(), base.groupName(), unlinked);
    }

    public JoinResult requestJoin(String token, UUID userId, String displayName) {
        InvitePreview preview = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("invite_token_not_found"));

        UUID groupId = preview.groupId();
        String trimmedDisplayName = displayName.trim();

        Optional<String> existingStatus = groupRepository.findMembershipStatus(groupId, userId);

        if (existingStatus.isPresent()) {
            if ("approved".equals(existingStatus.get())) {
                throw new AlreadyMemberException("already_member_of_group");
            }
            // pending — idempotent return
            return new JoinResult("pending", false);
        }

        groupRepository.addPendingMember(groupId, userId, trimmedDisplayName);
        return new JoinResult("pending", true);
    }

    public void claimGhostMember(String token, UUID userId, UUID memberId) {
        InvitePreview base = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("invite_token_not_found"));
        UUID groupId = base.groupId();

        Optional<String> existingStatus = groupRepository.findMembershipStatus(groupId, userId);
        if (existingStatus.isPresent()) {
            if ("approved".equals(existingStatus.get())) {
                throw new AlreadyMemberException("already_member_of_group");
            }
            throw new PendingJoinExistsException("pending_join_exists");
        }

        int rowsAffected = groupRepository.claimGhostMember(memberId, groupId, userId);
        if (rowsAffected == 0) {
            if (groupRepository.findMemberById(memberId, groupId).isEmpty()) {
                throw new NotFoundException("member_not_found");
            }
            throw new GhostMemberAlreadyClaimedException("ghost_member_already_claimed");
        }
    }
}
