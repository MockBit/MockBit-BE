package com.example.mockbit.stats.presentation;

import com.example.mockbit.stats.application.UsageStatsService;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자의 서비스 이용 통계. /api/admin 아래의 주소는 AdminInterceptor가 관리자인지 먼저 확인한다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final UsageStatsService usageStatsService;

    @GetMapping
    public ResponseEntity<UsageStatsAppResponse> stats(@RequestParam(required = false) String days) {
        return ResponseEntity.ok(usageStatsService.getStats(days));
    }
}
