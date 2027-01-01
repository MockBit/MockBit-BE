package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.request.ReportCreateAppRequest;
import com.example.mockbit.community.application.response.MySuspensionAppResponse;
import com.example.mockbit.community.application.response.ReportCreatedAppResponse;
import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportReason;
import com.example.mockbit.community.domain.ReportStatus;
import com.example.mockbit.community.domain.ReportTargetType;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.user.application.UserReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 커뮤니티 신고 접수와 본인의 이용 정지 상태 조회. 로그인한 사용자만 쓸 수 있다.
 * 신고를 검토하고 조치하는 일은 ModerationService가 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportService {

    private final ReportRepository reportRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final UserReader userReader;
    private final CommunityGuard communityGuard;

    /**
     * 글·댓글·사용자를 신고한다. 자기 자신은 신고할 수 없고,
     * 같은 대상에 낸 신고가 아직 검토를 기다리고 있으면 또 낼 수 없다.
     */
    @Transactional
    public ReportCreatedAppResponse report(Long reporterId, ReportCreateAppRequest request) {
        ReportTargetType targetType = parse(ReportTargetType.class, request.targetType());
        ReportReason reason = parse(ReportReason.class, request.reason());
        Long targetId = request.targetId();
        String detail = request.detail() == null || request.detail().isBlank() ? null : request.detail().strip();
        if (targetId == null || (detail != null && detail.length() > Report.MAX_DETAIL_LENGTH)) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT);
        }

        userReader.getMemberForUpdate(reporterId);
        Report report = switch (targetType) {
            case POST -> postRepository.findById(targetId)
                    .map(post -> Report.ofPost(reporterId, post, reason, detail))
                    .orElseThrow(() -> new MockBitException(MockbitErrorCode.REPORT_TARGET_NOT_FOUND));
            case COMMENT -> commentRepository.findById(targetId)
                    .map(comment -> Report.ofComment(reporterId, comment, reason, detail))
                    .orElseThrow(() -> new MockBitException(MockbitErrorCode.REPORT_TARGET_NOT_FOUND));
            case USER -> {
                if (!userReader.exists(targetId)) {
                    throw new MockBitException(MockbitErrorCode.REPORT_TARGET_NOT_FOUND);
                }
                yield Report.ofUser(reporterId, targetId, reason, detail);
            }
        };
        if (report.getTargetUserId().equals(reporterId)) {
            throw new MockBitException(MockbitErrorCode.CANNOT_REPORT_SELF);
        }
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, targetType, targetId, ReportStatus.PENDING)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_REPORTED);
        }

        reportRepository.save(report);
        log.info("신고를 접수했습니다. - Reporter: {}, Target: {} {}", reporterId, targetType, targetId);
        return new ReportCreatedAppResponse(report.getId());
    }

    @Transactional(readOnly = true)
    public MySuspensionAppResponse getMySuspension(Long userId) {
        userReader.getMember(userId);
        return communityGuard.currentSuspension(userId)
                .map(MySuspensionAppResponse::of)
                .orElseGet(MySuspensionAppResponse::none);
    }

    private <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT);
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT);
        }
    }
}
