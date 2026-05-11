package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.expense.dto.UpdateExpenseRequest;
import com.pagamepobre.api.expense.dto.UpdateExpenseResponse;
import com.pagamepobre.api.expense.model.Expense;
import com.pagamepobre.api.expense.model.ExpenseParticipant;
import com.pagamepobre.api.expense.repository.ExpenseRepository;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class UpdateExpense {

    private final ExpenseRepository expenseRepository;
    private final GroupRepository groupRepository;
    private final BalanceRecomputer balanceRecomputer;

    public UpdateExpense(ExpenseRepository expenseRepository, GroupRepository groupRepository, BalanceRecomputer balanceRecomputer) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
        this.balanceRecomputer = balanceRecomputer;
    }

    @Transactional
    public UpdateExpenseResponse execute(UUID groupId, UUID expenseId, UpdateExpenseRequest request, UUID authenticatedUserId) {
        if (!groupRepository.isMember(groupId, authenticatedUserId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        Expense expense = expenseRepository.findByIdInGroup(expenseId, groupId)
            .orElseThrow(() -> new NotFoundException("expense_not_found"));

        UUID payerId;
        try {
            payerId = UUID.fromString(request.payerId());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("payer_id_must_be_valid_uuid");
        }

        if (!groupRepository.isMemberById(groupId, payerId)) {
            throw new IllegalArgumentException("payer_not_group_member");
        }

        List<UUID> participantIds = request.participantIds().stream()
            .map(pid -> {
                try {
                    return UUID.fromString(pid);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("participant_id_must_be_valid_uuid");
                }
            })
            .distinct()
            .collect(Collectors.toList());

        if (!participantIds.contains(payerId)) {
            participantIds.add(payerId);
        }

        if (participantIds.size() < 2) {
            throw new IllegalArgumentException("at_least_two_participants_required");
        }

        if (!expenseRepository.areAllApprovedMembers(groupId, participantIds)) {
            throw new IllegalArgumentException("all_participants_must_be_approved_members");
        }

        Instant updatedAt = Instant.now();
        expenseRepository.updateExpenseFields(expenseId, payerId, request.amountCents(), request.description().trim(), updatedAt);
        expenseRepository.deleteParticipantsForExpense(expenseId);
        for (UUID participantId : participantIds) {
            expenseRepository.addParticipant(new ExpenseParticipant(
                UUID.randomUUID(), expenseId, participantId
            ));
        }

        balanceRecomputer.recompute(groupId);

        return new UpdateExpenseResponse(
            expenseId.toString(),
            groupId.toString(),
            request.amountCents(),
            request.description().trim(),
            payerId.toString(),
            participantIds.stream().map(UUID::toString).toList(),
            expense.createdAt().toString(),
            updatedAt.toString()
        );
    }

}
