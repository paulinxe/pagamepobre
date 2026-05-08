package com.pagamepobre.api.expense.controller;

import com.pagamepobre.api.expense.dto.CreateExpenseRequest;
import com.pagamepobre.api.expense.dto.CreateExpenseResponse;
import com.pagamepobre.api.expense.service.CreateExpense;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/expenses")
public class ExpenseController {

    private final CreateExpense createExpense;

    public ExpenseController(CreateExpense createExpense) {
        this.createExpense = createExpense;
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
            throw new IllegalArgumentException("Missing Idempotency-Key header");
        }
        CreateExpenseResponse response = createExpense.execute(groupId, request, authenticatedUserId, idempotencyKey);
        return ResponseEntity.status(201).body(response);
    }
}
