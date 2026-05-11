package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.expense.dto.BalanceEntryResponse;
import com.pagamepobre.api.expense.dto.GroupBalancesResponse;
import com.pagamepobre.api.expense.repository.ExpenseRepository;
import com.pagamepobre.api.expense.repository.ExpenseRepository.BalanceSnapshotEntry;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class GetGroupBalances {

    private final ExpenseRepository expenseRepository;
    private final GroupRepository groupRepository;

    public GetGroupBalances(ExpenseRepository expenseRepository, GroupRepository groupRepository) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
    }

    public GroupBalancesResponse execute(UUID groupId, UUID authenticatedUserId) {
        if (!groupRepository.isMember(groupId, authenticatedUserId)) {
            throw new ForbiddenException("forbidden");
        }

        List<BalanceSnapshotEntry> entries = expenseRepository.findBalanceSnapshotsWithDisplayNames(groupId);

        List<BalanceEntryResponse> dtos = entries.stream()
            .map(e -> new BalanceEntryResponse(e.memberId().toString(), e.displayName(), e.netBalanceCents()))
            .toList();

        return new GroupBalancesResponse(dtos);
    }
}
