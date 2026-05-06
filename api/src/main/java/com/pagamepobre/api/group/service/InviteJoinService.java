package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.AlreadyMemberException;
import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.group.model.InvitePreview;
import com.pagamepobre.api.group.repository.GroupRepository;
import com.pagamepobre.api.group.repository.InviteTokenRepository;
import org.springframework.stereotype.Service;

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
        return inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("Invite token not found"));
    }

    public JoinResult requestJoin(String token, UUID userId, String displayName) {
        InvitePreview preview = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("Invite token not found"));

        UUID groupId = preview.groupId();
        String trimmedDisplayName = displayName.trim();

        Optional<String> existingStatus = groupRepository.findMembershipStatus(groupId, userId);

        if (existingStatus.isPresent()) {
            if ("approved".equals(existingStatus.get())) {
                throw new AlreadyMemberException("You are already a member of this group");
            }
            // pending — idempotent return
            return new JoinResult("pending", false);
        }

        groupRepository.addPendingMember(groupId, userId, trimmedDisplayName);
        return new JoinResult("pending", true);
    }
}
