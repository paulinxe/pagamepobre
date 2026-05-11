package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.group.dto.AddedGhostMemberResponse;
import com.pagamepobre.api.group.dto.MemberRosterResponse;
import com.pagamepobre.api.group.dto.MemberStatusResponse;
import com.pagamepobre.api.group.dto.PendingMemberResponse;
import com.pagamepobre.api.group.dto.PendingMembersResponse;
import com.pagamepobre.api.group.dto.RosterMemberResponse;
import com.pagamepobre.api.group.model.RosterEntry;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class MembershipService {

    private final GroupRepository groupRepository;

    public MembershipService(GroupRepository groupRepository) {
        this.groupRepository = groupRepository;
    }

    public MemberRosterResponse listRoster(UUID groupId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        List<RosterEntry> entries = groupRepository.findApprovedMembers(groupId);
        List<RosterMemberResponse> members = entries.stream()
            .map(e -> new RosterMemberResponse(
                e.id().toString(),
                e.userId() != null ? e.userId().toString() : null,
                e.displayName(),
                e.joinedAt().toString()
            ))
            .toList();

        return new MemberRosterResponse(members);
    }

    public PendingMembersResponse listPending(UUID groupId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        List<PendingMemberResponse> members = groupRepository.findPendingMembers(groupId).stream()
            .map(m -> new PendingMemberResponse(
                m.id().toString(),
                m.displayName(),
                m.joinedAt().toString()
            ))
            .toList();

        return new PendingMembersResponse(members);
    }

    public MemberStatusResponse approve(UUID groupId, UUID memberId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        int rowsAffected = groupRepository.approveMember(memberId, groupId);
        if (rowsAffected == 1) {
            return new MemberStatusResponse("approved");
        }

        // rowsAffected == 0: distinguish 404 vs idempotent
        if (groupRepository.findMemberById(memberId, groupId).isEmpty()) {
            throw new NotFoundException("member_not_found");
        }

        // Member exists but is already approved
        return new MemberStatusResponse("approved");
    }

    public AddedGhostMemberResponse addGhostMember(UUID groupId, UUID requesterId, String displayName) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }
        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }
        UUID memberId = groupRepository.addGhostMember(groupId, displayName.trim());
        return new AddedGhostMemberResponse(memberId.toString(), displayName.trim());
    }

    public void decline(UUID groupId, UUID memberId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        int rowsAffected = groupRepository.declineMember(memberId, groupId);
        if (rowsAffected == 0) {
            throw new NotFoundException("member_not_found");
        }
    }
}
