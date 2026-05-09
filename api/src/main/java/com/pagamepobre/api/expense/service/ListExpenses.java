package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.expense.dto.ExpenseListItem;
import com.pagamepobre.api.expense.dto.ListExpensesResponse;
import com.pagamepobre.api.expense.repository.ExpenseRepository;
import com.pagamepobre.api.expense.repository.ExpenseRepository.ExpensePageRow;
import com.pagamepobre.api.group.repository.GroupRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ListExpenses {

    private final ExpenseRepository expenseRepository;
    private final GroupRepository groupRepository;

    public ListExpenses(ExpenseRepository expenseRepository, GroupRepository groupRepository) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
    }

    public ListExpensesResponse execute(UUID groupId, UUID authenticatedUserId, int pageSize, @Nullable String cursor) {
        if (!groupRepository.isMember(groupId, authenticatedUserId)) {
            throw new ForbiddenException("forbidden");
        }

        Instant cursorAt = decodeCursor(cursor);

        List<ExpensePageRow> rows = expenseRepository.findExpensesPage(groupId, pageSize + 1, cursorAt);

        boolean hasNextPage = rows.size() > pageSize;
        List<ExpensePageRow> page = hasNextPage ? rows.subList(0, pageSize) : rows;

        String nextCursor = null;
        if (hasNextPage && !page.isEmpty()) {
            nextCursor = encodeNextCursor(page.get(page.size() - 1).createdAt());
        }

        Map<UUID, List<UUID>> participantMap;
        if (page.isEmpty()) {
            participantMap = Map.of();
        } else {
            List<UUID> expenseIds = page.stream().map(ExpensePageRow::id).toList();
            participantMap = expenseRepository.findParticipantsByExpenseIds(expenseIds);
        }

        List<ExpenseListItem> items = page.stream()
            .map(row -> new ExpenseListItem(
                row.id().toString(),
                row.groupId().toString(),
                row.payerId().toString(),
                row.payerDisplayName(),
                row.amountCents(),
                row.description(),
                participantMap.getOrDefault(row.id(), List.of()).stream()
                    .map(UUID::toString).toList(),
                row.createdAt().toString(),
                row.updatedAt() != null ? row.updatedAt().toString() : null
            ))
            .toList();

        long totalAmountCents = expenseRepository.sumAmountCentsByGroupId(groupId);

        return new ListExpensesResponse(items, nextCursor, totalAmountCents);
    }

    private Instant decodeCursor(@Nullable String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            return Instant.parse(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private String encodeNextCursor(Instant createdAt) {
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(createdAt.toString().getBytes(StandardCharsets.UTF_8));
    }
}