package com.example.mockbit.community.application.response;

import java.util.List;

public record SuspensionPageAppResponse(
        List<SuspensionAppResponse> suspensions,
        String nextCursor
) {
}
