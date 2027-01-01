package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.ReportReason;

import java.util.Arrays;
import java.util.List;

public record ReportReasonsAppResponse(List<Item> reasons) {

    public record Item(String code, String label) {
    }

    public static ReportReasonsAppResponse all() {
        return new ReportReasonsAppResponse(Arrays.stream(ReportReason.values())
                .map(reason -> new Item(reason.name(), reason.label()))
                .toList());
    }
}
