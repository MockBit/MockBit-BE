package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.ReportService;
import com.example.mockbit.community.application.request.ReportCreateAppRequest;
import com.example.mockbit.community.application.response.MySuspensionAppResponse;
import com.example.mockbit.community.application.response.ReportCreatedAppResponse;
import com.example.mockbit.community.application.response.ReportReasonsAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 커뮤니티 신고와 본인의 이용 정지 상태.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/community")
public class ReportController {

    private final ReportService reportService;

    /**
     * 고를 수 있는 신고 사유. 로그인 없이 부를 수 있다.
     */
    @GetMapping("/reports/reasons")
    public ResponseEntity<ReportReasonsAppResponse> reasons() {
        return ResponseEntity.ok(ReportReasonsAppResponse.all());
    }

    @PostMapping("/reports")
    public ResponseEntity<ReportCreatedAppResponse> report(@Login Long userId, @RequestBody ReportCreateAppRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.report(userId, request));
    }

    @GetMapping("/me/suspension")
    public ResponseEntity<MySuspensionAppResponse> mySuspension(@Login Long userId) {
        return ResponseEntity.ok(reportService.getMySuspension(userId));
    }
}
