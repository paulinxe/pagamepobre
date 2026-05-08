package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.NotFoundException;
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
            throw new NotFoundException("Group not found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("Only group members may view the member roster");
        }

        List<RosterEntry> entries = groupRepository.findApprovedMembers(groupId);
        List<RosterMemberResponse> members = entries.stream()
            .map(e -> new RosterMemberResponse(
                e.userId().toString(),
                e.displayName(),
                e.joinedAt().toString()
            ))
            .toList();

        return new MemberRosterResponse(members);
    }

    public PendingMembersResponse listPending(UUID groupId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("Group not found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("Only group members may perform this action");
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
            throw new NotFoundException("Group not found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("Only group members may perform this action");
        }

        int rowsAffected = groupRepository.approveMember(memberId, groupId);
        if (rowsAffected == 1) {
            return new MemberStatusResponse("approved");
        }

        // rowsAffected == 0: distinguish 404 vs idempotent
        if (groupRepository.findMemberById(memberId, groupId).isEmpty()) {
            throw new NotFoundException("Member not found");
        }

        // Member exists but is already approved
        return new MemberStatusResponse("approved");
    }

    public void decline(UUID groupId, UUID memberId, UUID requesterId) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("Group not found");
        }

        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("Only group members may perform this action");
        }

        int rowsAffected = groupRepository.declineMember(memberId, groupId);
        if (rowsAffected == 0) {
            throw new NotFoundException("Member not found");
        }
    }
}
