package com.pagamepobre.api.expense.controller;

import com.pagamepobre.api.expense.dto.CreateExpenseRequest;
import com.pagamepobre.api.expense.dto.CreateExpenseResponse;
import com.pagamepobre.api.expense.dto.ListExpensesResponse;
import com.pagamepobre.api.expense.dto.UpdateExpenseRequest;
import com.pagamepobre.api.expense.dto.UpdateExpenseResponse;
import com.pagamepobre.api.expense.service.CreateExpense;
import com.pagamepobre.api.expense.service.DeleteExpense;
import com.pagamepobre.api.expense.service.ListExpenses;
import com.pagamepobre.api.expense.service.UpdateExpense;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/expenses")
public class ExpenseController {

    private final CreateExpense createExpense;
    private final ListExpenses listExpenses;
    private final UpdateExpense updateExpense;
    private final DeleteExpense deleteExpenseService;

    public ExpenseController(CreateExpense createExpense, ListExpenses listExpenses, UpdateExpense updateExpense, DeleteExpense deleteExpenseService) {
        this.createExpense = createExpense;
        this.listExpenses = listExpenses;
        this.updateExpense = updateExpense;
        this.deleteExpenseService = deleteExpenseService;
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping
    public ResponseEntity<CreateExpenseResponse> create(
            @PathVariable UUID groupId,
            @Valid @RequestBody CreateExpenseRequest request,
            Authentication auth,
            HttpServletRequest httpRequest) {
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        String idempotencyKey = httpRequest.getHeader("Idempotency-Key");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("missing_idempotency_key");
        }
        CreateExpenseResponse response = createExpense.execute(groupId, request, authenticatedUserId, idempotencyKey);
        return ResponseEntity.status(201).body(response);
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @PutMapping("/{expenseId}")
    public ResponseEntity<UpdateExpenseResponse> update(
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId,
            @Valid @RequestBody UpdateExpenseRequest request,
            Authentication auth) {
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(updateExpense.execute(groupId, expenseId, request, authenticatedUserId));
    }

    // TODO(story-6.2): rate limit — write-operation policy
    @DeleteMapping("/{expenseId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId,
            Authentication auth) {
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        deleteExpenseService.execute(groupId, expenseId, authenticatedUserId);
        return ResponseEntity.noContent().build();
    }

    // TODO(story-6.2): rate limit — read-operation policy
    @GetMapping
    public ResponseEntity<ListExpensesResponse> list(
            @PathVariable UUID groupId,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String cursor,
            Authentication auth) {
        int clampedPageSize = Math.max(1, Math.min(50, pageSize));
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(listExpenses.execute(groupId, authenticatedUserId, clampedPageSize, cursor));
    }
}
