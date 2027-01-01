package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.ModerationService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.request.ReportResolveAppRequest;
import com.example.mockbit.community.application.response.ReportAppResponse;
import com.example.mockbit.community.application.response.ReportPageAppResponse;
import com.example.mockbit.community.application.response.SuspensionAppResponse;
import com.example.mockbit.community.application.response.SuspensionPageAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자의 커뮤니티 신고 검토와 이용 정지 관리.
 * /api/admin 아래의 주소는 AdminInterceptor가 관리자인지 먼저 확인한다. 관리자가 아니면 403이다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin")
public class AdminCommunityController {

    private final ModerationService moderationService;

    @GetMapping("/reports")
    public ResponseEntity<ReportPageAppResponse> reports(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size
    ) {
        return ResponseEntity.ok(moderationService.getReports(status, PageQuery.of(cursor, size)));
    }

    @GetMapping("/reports/{reportId}")
    public ResponseEntity<ReportAppResponse> report(@PathVariable Long reportId) {
        return ResponseEntity.ok(moderationService.getReport(reportId));
    }

    @PostMapping("/reports/{reportId}/resolve")
    public ResponseEntity<ReportAppResponse> resolve(
            @Login Long adminId,
            @PathVariable Long reportId,
            @RequestBody ReportResolveAppRequest request
    ) {
        return ResponseEntity.ok(moderationService.resolve(adminId, reportId, request));
    }

    @GetMapping("/suspensions")
    public ResponseEntity<SuspensionPageAppResponse> suspensions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size
    ) {
        return ResponseEntity.ok(moderationService.getSuspensions(status, PageQuery.of(cursor, size)));
    }

    @PostMapping("/suspensions/{suspensionId}/lift")
    public ResponseEntity<SuspensionAppResponse> lift(@Login Long adminId, @PathVariable Long suspensionId) {
        return ResponseEntity.ok(moderationService.lift(adminId, suspensionId));
    }
}
