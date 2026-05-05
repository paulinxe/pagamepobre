package com.pagamepobre.api.group.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.group.repository.GroupRepository;
import com.pagamepobre.api.group.repository.InviteTokenRepository;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Service
public class InviteService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final GroupRepository groupRepository;
    private final InviteTokenRepository inviteTokenRepository;

    public InviteService(GroupRepository groupRepository, InviteTokenRepository inviteTokenRepository) {
        this.groupRepository = groupRepository;
        this.inviteTokenRepository = inviteTokenRepository;
    }

    public String getOrCreateToken(UUID groupId, UUID requesterId) {
        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("Not a member of this group");
        }

        String token = generateToken();
        return inviteTokenRepository.saveOrGet(groupId, token);
    }

    private String generateToken() {
        byte[] bytes = new byte[24]; // 192 bits of entropy
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
