package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.request.ReportResolveAppRequest;
import com.example.mockbit.community.application.response.ReportAppResponse;
import com.example.mockbit.community.application.response.ReportPageAppResponse;
import com.example.mockbit.community.application.response.SuspensionAppResponse;
import com.example.mockbit.community.application.response.SuspensionPageAppResponse;
import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportDecision;
import com.example.mockbit.community.domain.ReportStatus;
import com.example.mockbit.community.domain.ReportTargetType;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 관리자의 신고 검토와 커뮤니티 이용 정지. 관리자만 부를 수 있다(관리자 확인은 AdminInterceptor가 한다).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ModerationService {

    private static final String ALL = "ALL";
    private static final String ACTIVE = "ACTIVE";

    private final ReportRepository reportRepository;
    private final SuspensionRepository suspensionRepository;
    private final UserReader userReader;
    private final PostService postService;
    private final CommentService commentService;
    private final ReportAssembler reportAssembler;
    private final Clock clock;
    private final EntityManager entityManager;

    /**
     * @param status PENDING(기본), RESOLVED, DISMISSED, ALL 가운데 하나
     */
    @Transactional(readOnly = true)
    public ReportPageAppResponse getReports(String status, PageQuery query) {
        String filter = status == null || status.isBlank() ? ReportStatus.PENDING.name() : status.strip().toUpperCase(Locale.ROOT);
        List<Report> rows;
        if (ALL.equals(filter)) {
            rows = reportRepository.findLatest(query.beforeId(), query.limitWithLookahead());
        } else {
            rows = reportRepository.findLatestByStatus(parseStatus(filter), query.beforeId(), query.limitWithLookahead());
        }
        CursorPage<Report> page = CursorPage.of(rows, query.size(), Report::getId);
        return new ReportPageAppResponse(
                reportAssembler.assemble(page.items()), page.nextCursor(), reportRepository.countByStatus(ReportStatus.PENDING));
    }

    @Transactional(readOnly = true)
    public ReportAppResponse getReport(Long reportId) {
        return reportAssembler.assembleDetail(reportRepository.findById(reportId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.REPORT_NOT_FOUND)));
    }

    /**
     * 신고를 검토하고 닫는다. 기각, 글·댓글 삭제, 일시 정지, 영구 정지 가운데 하나를 고른다.
     * 같은 대상에 대한 다른 대기 중 신고도 같은 결과로 함께 닫는다.
     */
    @Transactional
    public ReportAppResponse resolve(Long adminId, Long reportId, ReportResolveAppRequest request) {
        ReportDecision decision = parseDecision(request.decision());
        String reason = limited(request.reason(), Suspension.MAX_REASON_LENGTH);
        String note = limited(request.note(), Report.MAX_NOTE_LENGTH);

        Report report = reportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.REPORT_NOT_FOUND));
        entityManager.refresh(report, LockModeType.PESSIMISTIC_WRITE);
        if (!report.isPending()) {
            throw new MockBitException(MockbitErrorCode.REPORT_ALREADY_HANDLED);
        }
        if (decision == ReportDecision.DELETE_CONTENT && report.getTargetType() == ReportTargetType.USER) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT_DECISION);
        }

        Instant now = clock.instant();
        Long suspensionId = decision.isSuspension()
                ? suspend(adminId, report, decision, request.days(), reason, now).getId()
                : null;
        if (decision == ReportDecision.DELETE_CONTENT
                || (decision.isSuspension() && Boolean.TRUE.equals(request.deleteContent()))) {
            deleteContent(report);
        }

        report.handle(decision, adminId, note, suspensionId, now);
        reportRepository.findOthersOnSameTargetForUpdate(
                        report.getTargetType(), report.getTargetId(), ReportStatus.PENDING, report.getId())
                .forEach(other -> other.handle(decision, adminId, note, suspensionId, now));
        reportRepository.flush();
        log.info("신고를 처리했습니다. - Admin: {}, Report: {}, Decision: {}", adminId, reportId, decision);
        return reportAssembler.assembleDetail(report);
    }

    /**
     * @param status ACTIVE(기본: 지금 효력이 있는 정지만), ALL 가운데 하나
     */
    @Transactional(readOnly = true)
    public SuspensionPageAppResponse getSuspensions(String status, PageQuery query) {
        String filter = status == null || status.isBlank() ? ACTIVE : status.strip().toUpperCase(Locale.ROOT);
        List<Suspension> rows;
        if (ALL.equals(filter)) {
            rows = suspensionRepository.findLatest(query.beforeId(), query.limitWithLookahead());
        } else if (ACTIVE.equals(filter)) {
            rows = suspensionRepository.findLatestActive(clock.instant(), query.beforeId(), query.limitWithLookahead());
        } else {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
        CursorPage<Suspension> page = CursorPage.of(rows, query.size(), Suspension::getId);
        return new SuspensionPageAppResponse(reportAssembler.assembleSuspensions(page.items()), page.nextCursor());
    }

    /**
     * 정지를 해제한다. 이미 해제됐거나 끝난 정지여도 성공으로 답한다.
     */
    @Transactional
    public SuspensionAppResponse lift(Long adminId, Long suspensionId) {
        Suspension suspension = suspensionRepository.findById(suspensionId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.SUSPENSION_NOT_FOUND));
        suspension.lift(adminId, clock.instant());
        suspensionRepository.flush();
        log.info("정지를 해제했습니다. - Admin: {}, Suspension: {}, User: {}", adminId, suspensionId, suspension.getUserId());
        return reportAssembler.assembleSuspensions(List.of(suspension)).get(0);
    }

    /**
     * 대상 사용자 행을 잠그고 정지한다. 이미 효력이 있는 정지가 있으면 새 정지로 바꾼다.
     */
    private Suspension suspend(Long adminId, Report report, ReportDecision decision, Integer days, String reason, Instant now) {
        boolean temporary = decision == ReportDecision.SUSPEND_TEMPORARY;
        if (temporary && (days == null || days < 1 || days > Suspension.MAX_DAYS)) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT_DECISION);
        }
        User target = userReader.getUserForUpdate(report.getTargetUserId());
        if (target.isAdmin()) {
            throw new MockBitException(MockbitErrorCode.CANNOT_SUSPEND_ADMIN);
        }
        suspensionRepository.findActiveByUserId(target.getId(), now)
                .forEach(previous -> previous.lift(adminId, now));
        Suspension suspension = temporary
                ? Suspension.temporary(target.getId(), days, reason, report.getId(), adminId, now)
                : Suspension.permanent(target.getId(), reason, report.getId(), adminId, now);
        return suspensionRepository.saveAndFlush(suspension);
    }

    private void deleteContent(Report report) {
        switch (report.getTargetType()) {
            case POST -> postService.removeByAdmin(report.getTargetId());
            case COMMENT -> commentService.removeByAdmin(report.getTargetId());
            case USER -> {
                // 사용자 신고에는 지울 글·댓글이 없다.
            }
        }
    }

    private ReportStatus parseStatus(String value) {
        try {
            return ReportStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }

    private ReportDecision parseDecision(String value) {
        if (value == null || value.isBlank()) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT_DECISION);
        }
        try {
            return ReportDecision.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT_DECISION);
        }
    }

    /**
     * 앞뒤 공백을 빼고, 비어 있으면 null로 본다. 한도를 넘으면 받지 않는다.
     */
    private String limited(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.length() > maxLength) {
            throw new MockBitException(MockbitErrorCode.INVALID_REPORT_DECISION);
        }
        return trimmed;
    }
}
