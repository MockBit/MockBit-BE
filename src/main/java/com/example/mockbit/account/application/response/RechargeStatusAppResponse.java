package com.example.mockbit.account.application.response;

public record RechargeStatusAppResponse(
        String amount,
        int dailyLimit,
        int remainingCount
) {
}
