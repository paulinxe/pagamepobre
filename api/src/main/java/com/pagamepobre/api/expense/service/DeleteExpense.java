package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.NotFoundException;
    import com.pagamepobre.api.expense.repository.ExpenseRepository;
    import com.pagamepobre.api.group.repository.GroupRepository;
    import org.springframework.stereotype.Service;
    import org.springframework.transaction.annotation.Transactional;

    import java.util.UUID;

    @Service
    public class DeleteExpense {

    private final ExpenseRepository expenseRepository;
    private final GroupRepository groupRepository;
    private final BalanceRecomputer balanceRecomputer;

    public DeleteExpense(ExpenseRepository expenseRepository, GroupRepository groupRepository, BalanceRecomputer balanceRecomputer) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
        this.balanceRecomputer = balanceRecomputer;
    }

    @SuppressWarnings("unused")
    @Transactional
    public void execute(UUID groupId, UUID expenseId, UUID authenticatedUserId) {
        if (!groupRepository.isMember(groupId, authenticatedUserId)) {
            throw new ForbiddenException("caller_not_group_member");
        }

        var found = expenseRepository.findByIdInGroup(expenseId, groupId)
            .orElseThrow(() -> new NotFoundException("expense_not_found"));

        expenseRepository.deleteExpense(expenseId);
        balanceRecomputer.recompute(groupId);
    }
}
