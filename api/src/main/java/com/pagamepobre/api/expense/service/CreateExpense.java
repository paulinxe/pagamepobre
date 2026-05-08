package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.expense.dto.CreateExpenseRequest;
import com.pagamepobre.api.expense.dto.CreateExpenseResponse;
import com.pagamepobre.api.expense.model.Expense;
import com.pagamepobre.api.expense.model.ExpenseParticipant;
import com.pagamepobre.api.expense.repository.ExpenseRepository;
import com.pagamepobre.api.expense.repository.ExpenseRepository.ExpenseWithAllParticipants;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CreateExpense {

    private final ExpenseRepository expenseRepository;
    private final GroupRepository groupRepository;

    public CreateExpense(ExpenseRepository expenseRepository, GroupRepository groupRepository) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
    }

    @Transactional
    public CreateExpenseResponse execute(UUID groupId, CreateExpenseRequest request, UUID authenticatedUserId, String idempotencyKey) {
        // Authorization: authenticated user must be an approved member
        if (!groupRepository.isMember(groupId, authenticatedUserId)) {
            throw new ForbiddenException("You are not a member of this group");
        }

        // Parse payerId
        UUID payerId;
        try {
            payerId = UUID.fromString(request.payerId());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("payerId must be a valid UUID");
        }

        // Payer validation: must be an approved member
        if (!groupRepository.isMember(groupId, payerId)) {
            throw new IllegalArgumentException("payerId is not an approved member of the group");
        }

        // Participant validation
        List<UUID> participantIds = request.participantIds().stream()
            .map(pid -> {
                try {
                    return UUID.fromString(pid);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("participantIds contains an invalid UUID: " + pid);
                }
            })
            .distinct()
            .collect(Collectors.toList());

        // Auto-add payer if missing
        if (!participantIds.contains(payerId)) {
            participantIds.add(payerId);
        }

        // Minimum 2 unique participants
        if (participantIds.size() < 2) {
            throw new IllegalArgumentException("participantIds must contain at least 2 unique participants including the payer");
        }

        // All participants must be approved members
        if (!expenseRepository.areAllApprovedMembers(groupId, participantIds)) {
            throw new IllegalArgumentException("All participantIds must be approved members of the group");
        }

        // Idempotency check: query first to avoid PostgreSQL aborted-transaction issue on duplicate insert
        Optional<Expense> existing = expenseRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            List<ExpenseParticipant> existingParticipants = expenseRepository.findParticipantsByExpenseId(existing.get().id());
            return toResponse(existing.get(), existingParticipants);
        }

        // Build expense
        UUID expenseId = UUID.randomUUID();
        Instant now = Instant.now();
        Expense expense = new Expense(
            expenseId,
            groupId,
            payerId,
            request.amountCents(),
            request.description().trim(),
            authenticatedUserId,
            idempotencyKey,
            now
        );

        expenseRepository.createExpense(expense);

        // Add participants
        for (UUID participantId : participantIds) {
            expenseRepository.addParticipant(new ExpenseParticipant(
                UUID.randomUUID(), expenseId, participantId
            ));
        }

        // Recompute balance snapshots
        recomputeBalances(groupId);

        List<ExpenseParticipant> participants = expenseRepository.findParticipantsByExpenseId(expenseId);
        return toResponse(expense, participants);
    }

    private void recomputeBalances(UUID groupId) {
        List<ExpenseWithAllParticipants> expenses = expenseRepository.findAllExpensesWithParticipants(groupId);
        Map<UUID, Integer> netBalances = BalanceCalculator.computeNetBalances(expenses);

        expenseRepository.deleteBalanceSnapshotsForGroup(groupId);

        Instant computedAt = Instant.now();
        for (Map.Entry<UUID, Integer> entry : netBalances.entrySet()) {
            expenseRepository.insertBalanceSnapshot(groupId, entry.getKey(), entry.getValue(), computedAt);
        }
    }

    private CreateExpenseResponse toResponse(Expense expense, List<ExpenseParticipant> participants) {
        List<String> participantIds = participants.stream()
            .map(p -> p.userId().toString())
            .toList();

        return new CreateExpenseResponse(
            expense.id().toString(),
            expense.groupId().toString(),
            expense.amountCents(),
            expense.description(),
            expense.payerId().toString(),
            participantIds,
            expense.idempotencyKey(),
            expense.createdAt().toString()
        );
    }
}
