package com.example.mockbit.account.application.response;

public record RechargeAppResponse(
        String balance,
        String rechargedAmount,
        int remainingCount
) {
}
