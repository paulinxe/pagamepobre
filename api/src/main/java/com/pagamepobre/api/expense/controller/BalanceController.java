package com.pagamepobre.api.expense.controller;

import com.pagamepobre.api.expense.dto.GroupBalancesResponse;
import com.pagamepobre.api.expense.service.GetGroupBalances;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/balances")
public class BalanceController {

    private final GetGroupBalances getGroupBalances;

    public BalanceController(GetGroupBalances getGroupBalances) {
        this.getGroupBalances = getGroupBalances;
    }

    @GetMapping
    public ResponseEntity<GroupBalancesResponse> getBalances(
            @PathVariable UUID groupId,
            Authentication auth) {
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(getGroupBalances.execute(groupId, authenticatedUserId));
    }
}
