package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommentService;
import com.example.mockbit.community.application.ModerationService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.ReportAssembler;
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
import com.example.mockbit.community.domain.SuspensionType;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.user.application.UserReader;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static com.example.mockbit.community.CommunityFixtures.admin;
import static com.example.mockbit.community.CommunityFixtures.comment;
import static com.example.mockbit.community.CommunityFixtures.commentReport;
import static com.example.mockbit.community.CommunityFixtures.permanentSuspension;
import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.postReport;
import static com.example.mockbit.community.CommunityFixtures.temporarySuspension;
import static com.example.mockbit.community.CommunityFixtures.user;
import static com.example.mockbit.community.CommunityFixtures.userReport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ModerationServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T03:00:00Z");
    private static final Long ADMIN_ID = 99L;
    private static final Long REPORTER_ID = 1L;
    private static final Long TARGET_USER_ID = 2L;
    private static final Long POST_ID = 10L;
    private static final Long COMMENT_ID = 100L;
    private static final Long POST_REPORT_ID = 50L;
    private static final Long COMMENT_REPORT_ID = 51L;
    private static final Long USER_REPORT_ID = 52L;
    private static final Long NEW_SUSPENSION_ID = 700L;

    private ReportRepository reportRepository;
    private SuspensionRepository suspensionRepository;
    private UserReader userReader;
    private PostService postService;
    private CommentService commentService;
    private EntityManager entityManager;
    private ModerationService service;

    private Report postReport;
    private Report commentReport;
    private Report userReport;

    @BeforeEach
    void setUp() {
        reportRepository = mock(ReportRepository.class);
        suspensionRepository = mock(SuspensionRepository.class);
        userReader = mock(UserReader.class);
        postService = mock(PostService.class);
        commentService = mock(CommentService.class);
        entityManager = mock(EntityManager.class);
        Clock clock = Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));
        ReportAssembler reportAssembler = new ReportAssembler(userReader, reportRepository, suspensionRepository,
                mock(PostRepository.class), mock(CommentRepository.class), mock(PostImageRepository.class), clock);
        service = new ModerationService(reportRepository, suspensionRepository, userReader, postService, commentService,
                reportAssembler, clock, entityManager);

        postReport = postReport(POST_REPORT_ID, REPORTER_ID, post(POST_ID, TARGET_USER_ID, "광고입니다"));
        commentReport = commentReport(COMMENT_REPORT_ID, REPORTER_ID, comment(COMMENT_ID, POST_ID, TARGET_USER_ID, null, "욕설"));
        userReport = userReport(USER_REPORT_ID, REPORTER_ID, TARGET_USER_ID);
        when(reportRepository.findByIdForUpdate(POST_REPORT_ID)).thenReturn(Optional.of(postReport));
        when(reportRepository.findByIdForUpdate(COMMENT_REPORT_ID)).thenReturn(Optional.of(commentReport));
        when(reportRepository.findByIdForUpdate(USER_REPORT_ID)).thenReturn(Optional.of(userReport));
        when(userReader.getUserForUpdate(TARGET_USER_ID)).thenReturn(user(TARGET_USER_ID, "바비"));
        // 저장하면 번호가 붙는다.
        when(suspensionRepository.saveAndFlush(any(Suspension.class))).thenAnswer(invocation -> {
            Suspension saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", NEW_SUSPENSION_ID);
            return saved;
        });
    }

    private static ReportResolveAppRequest decision(String decision) {
        return new ReportResolveAppRequest(decision, null, null, null, null);
    }

    private static ReportResolveAppRequest temporary(Integer days) {
        return new ReportResolveAppRequest("SUSPEND_TEMPORARY", days, null, null, null);
    }

    private Suspension savedSuspension() {
        ArgumentCaptor<Suspension> saved = ArgumentCaptor.forClass(Suspension.class);
        verify(suspensionRepository).saveAndFlush(saved.capture());
        return saved.getValue();
    }

    /* 신고 처리 */

    @Test
    void 기각하면_조치_없이_신고를_닫는다() {
        ReportAppResponse response = service.resolve(
                ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest(" dismiss ", null, null, null, "  문제없는 글  "));

        assertThat(postReport.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(postReport.getDecision()).isEqualTo(ReportDecision.DISMISS);
        assertThat(postReport.getHandledBy()).isEqualTo(ADMIN_ID);
        assertThat(postReport.getHandledAt()).isEqualTo(NOW);
        assertThat(postReport.getNote()).isEqualTo("문제없는 글");
        assertThat(postReport.getSuspensionId()).isNull();
        assertThat(postReport.isPending()).isFalse();

        assertThat(response.id()).isEqualTo(POST_REPORT_ID);
        assertThat(response.status()).isEqualTo("DISMISSED");
        assertThat(response.decision()).isEqualTo("DISMISS");
        assertThat(response.handledAt()).isEqualTo("2027-01-01T03:00:00Z");
        assertThat(response.note()).isEqualTo("문제없는 글");

        verifyNoInteractions(postService, commentService);
        verify(userReader, never()).getUserForUpdate(any());
        verify(suspensionRepository, never()).saveAndFlush(any());
    }

    @Test
    void 신고_행을_잠그고_최신_값으로_다시_읽은_뒤에_처리하고_끝에_반영한다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, decision("DISMISS"));

        InOrder order = inOrder(reportRepository, entityManager);
        order.verify(reportRepository).findByIdForUpdate(POST_REPORT_ID);
        order.verify(entityManager).refresh(postReport, LockModeType.PESSIMISTIC_WRITE);
        order.verify(reportRepository).findOthersOnSameTargetForUpdate(
                ReportTargetType.POST, POST_ID, ReportStatus.PENDING, POST_REPORT_ID);
        order.verify(reportRepository).flush();
    }

    @Test
    void 글_삭제로_처리하면_신고된_글을_지우고_조치한_신고로_닫는다() {
        ReportAppResponse response = service.resolve(ADMIN_ID, POST_REPORT_ID, decision("DELETE_CONTENT"));

        verify(postService).removeByAdmin(POST_ID);
        verifyNoInteractions(commentService);
        verify(suspensionRepository, never()).saveAndFlush(any());
        assertThat(postReport.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(postReport.getDecision()).isEqualTo(ReportDecision.DELETE_CONTENT);
        assertThat(postReport.getSuspensionId()).isNull();
        assertThat(response.status()).isEqualTo("RESOLVED");
    }

    @Test
    void 댓글_신고를_삭제로_처리하면_신고된_댓글을_지운다() {
        service.resolve(ADMIN_ID, COMMENT_REPORT_ID, decision("delete_content"));

        verify(commentService).removeByAdmin(COMMENT_ID);
        verifyNoInteractions(postService);
        assertThat(commentReport.getStatus()).isEqualTo(ReportStatus.RESOLVED);
    }

    @Test
    void 사용자_신고는_지울_글이_없어_삭제로_처리할_수_없다() {
        assertThatThrownBy(() -> service.resolve(ADMIN_ID, USER_REPORT_ID, decision("DELETE_CONTENT")))
                .isInstanceOf(MockBitException.class)
                .hasMessage("올바르지 않은 처리 내용입니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_REPORT_DECISION);

        assertThat(userReport.isPending()).isTrue();
        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 일시_정지로_처리하면_대상_사용자를_그_날_수만큼_정지하고_신고에_정지를_적는다() {
        ReportAppResponse response = service.resolve(
                ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 7, null, "  도배  ", "세 번째 신고"));

        Suspension suspension = savedSuspension();
        assertThat(suspension.getUserId()).isEqualTo(TARGET_USER_ID);
        assertThat(suspension.getType()).isEqualTo(SuspensionType.TEMPORARY);
        assertThat(suspension.getStartsAt()).isEqualTo(NOW);
        assertThat(suspension.getEndsAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(suspension.getReason()).isEqualTo("도배");
        assertThat(suspension.getReportId()).isEqualTo(POST_REPORT_ID);
        assertThat(suspension.getCreatedBy()).isEqualTo(ADMIN_ID);

        assertThat(postReport.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(postReport.getDecision()).isEqualTo(ReportDecision.SUSPEND_TEMPORARY);
        assertThat(postReport.getSuspensionId()).isEqualTo(NEW_SUSPENSION_ID);
        assertThat(postReport.getNote()).isEqualTo("세 번째 신고");
        assertThat(response.decision()).isEqualTo("SUSPEND_TEMPORARY");
        // 글을 지우라고 하지 않았으면 그대로 둔다.
        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 일시_정지는_1일부터_365일까지_정할_수_있다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, temporary(1));
        service.resolve(ADMIN_ID, COMMENT_REPORT_ID, temporary(365));

        ArgumentCaptor<Suspension> saved = ArgumentCaptor.forClass(Suspension.class);
        verify(suspensionRepository, org.mockito.Mockito.times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(Suspension::getEndsAt)
                .containsExactly(NOW.plus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(365)));
    }

    @Test
    void 일시_정지에_날_수가_없거나_1일보다_짧거나_365일보다_길면_아무_조치도_하지_않는다() {
        for (Integer days : new Integer[]{null, 0, -1, 366}) {
            assertThatThrownBy(() -> service.resolve(ADMIN_ID, POST_REPORT_ID, temporary(days)))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_REPORT_DECISION);
        }

        assertThat(postReport.isPending()).isTrue();
        assertThat(postReport.getHandledBy()).isNull();
        verify(userReader, never()).getUserForUpdate(any());
        verify(suspensionRepository, never()).saveAndFlush(any());
        verifyNoInteractions(postService);
    }

    @Test
    void 영구_정지로_처리하면_끝나는_시각_없이_정지하고_날_수는_보지_않는다() {
        service.resolve(ADMIN_ID, USER_REPORT_ID, new ReportResolveAppRequest("SUSPEND_PERMANENT", null, null, "사기", null));

        Suspension suspension = savedSuspension();
        assertThat(suspension.getUserId()).isEqualTo(TARGET_USER_ID);
        assertThat(suspension.getType()).isEqualTo(SuspensionType.PERMANENT);
        assertThat(suspension.getEndsAt()).isNull();
        assertThat(suspension.getReason()).isEqualTo("사기");
        assertThat(suspension.getReportId()).isEqualTo(USER_REPORT_ID);
        assertThat(userReport.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(userReport.getDecision()).isEqualTo(ReportDecision.SUSPEND_PERMANENT);
        assertThat(userReport.getSuspensionId()).isEqualTo(NEW_SUSPENSION_ID);
    }

    @Test
    void 정지하면서_글도_지우라고_하면_신고된_글이나_댓글을_함께_지운다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("SUSPEND_PERMANENT", null, true, null, null));
        service.resolve(ADMIN_ID, COMMENT_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 3, true, null, null));

        verify(postService).removeByAdmin(POST_ID);
        verify(commentService).removeByAdmin(COMMENT_ID);
    }

    @Test
    void 정지하면서_지우라고_하지_않았으면_글과_댓글은_그대로_둔다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("SUSPEND_PERMANENT", null, false, null, null));
        service.resolve(ADMIN_ID, COMMENT_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 3, null, null, null));

        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 사용자_신고로_정지하면서_지우라고_해도_지울_것이_없어_정지만_한다() {
        service.resolve(ADMIN_ID, USER_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 3, true, null, null));

        assertThat(savedSuspension().getUserId()).isEqualTo(TARGET_USER_ID);
        assertThat(userReport.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 기각하면서_지우라는_표시가_있어도_글을_지우지_않는다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("DISMISS", null, true, null, null));

        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 관리자는_정지할_수_없고_신고는_그대로_대기_중이다() {
        when(userReader.getUserForUpdate(TARGET_USER_ID)).thenReturn(admin(TARGET_USER_ID, "다른관리자"));

        for (ReportResolveAppRequest request : new ReportResolveAppRequest[]{temporary(7), decision("SUSPEND_PERMANENT")}) {
            assertThatThrownBy(() -> service.resolve(ADMIN_ID, POST_REPORT_ID, request))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("관리자는 정지할 수 없습니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.CANNOT_SUSPEND_ADMIN);
        }

        assertThat(postReport.isPending()).isTrue();
        verify(suspensionRepository, never()).saveAndFlush(any());
        verifyNoInteractions(postService);
    }

    @Test
    void 이미_효력이_있는_정지는_해제하고_새_정지로_바꾼다() {
        Suspension previous = temporarySuspension(600, TARGET_USER_ID, 3, NOW.minus(Duration.ofDays(1)));
        Suspension another = temporarySuspension(601, TARGET_USER_ID, 30, NOW.minus(Duration.ofDays(2)));
        when(suspensionRepository.findActiveByUserId(TARGET_USER_ID, NOW)).thenReturn(List.of(another, previous));

        service.resolve(ADMIN_ID, POST_REPORT_ID, decision("SUSPEND_PERMANENT"));

        for (Suspension lifted : List.of(previous, another)) {
            assertThat(lifted.getLiftedAt()).isEqualTo(NOW);
            assertThat(lifted.getLiftedBy()).isEqualTo(ADMIN_ID);
            assertThat(lifted.isActiveAt(NOW)).isFalse();
        }
        Suspension replaced = savedSuspension();
        assertThat(replaced.isPermanent()).isTrue();
        assertThat(replaced.isActiveAt(NOW)).isTrue();
    }

    @Test
    void 정지는_대상_사용자_행을_잠근_뒤에_만들고_그다음에_글을_지운다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 7, true, null, null));

        InOrder order = inOrder(reportRepository, userReader, suspensionRepository, postService);
        order.verify(reportRepository).findByIdForUpdate(POST_REPORT_ID);
        order.verify(userReader).getUserForUpdate(TARGET_USER_ID);
        order.verify(suspensionRepository).findActiveByUserId(TARGET_USER_ID, NOW);
        order.verify(suspensionRepository).saveAndFlush(any(Suspension.class));
        order.verify(postService).removeByAdmin(POST_ID);
        order.verify(reportRepository).flush();
    }

    @Test
    void 같은_대상에_대한_다른_대기_중_신고도_같은_결과로_함께_닫는다() {
        Report fromCarol = postReport(60, 3, post(POST_ID, TARGET_USER_ID, "광고입니다"));
        Report fromDave = postReport(61, 4, post(POST_ID, TARGET_USER_ID, "광고입니다"));
        when(reportRepository.findOthersOnSameTargetForUpdate(
                ReportTargetType.POST, POST_ID, ReportStatus.PENDING, POST_REPORT_ID)).thenReturn(List.of(fromCarol, fromDave));

        service.resolve(ADMIN_ID, POST_REPORT_ID, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 7, true, "도배", "묶어서 처리"));

        for (Report other : List.of(fromCarol, fromDave)) {
            assertThat(other.getStatus()).isEqualTo(ReportStatus.RESOLVED);
            assertThat(other.getDecision()).isEqualTo(ReportDecision.SUSPEND_TEMPORARY);
            assertThat(other.getHandledBy()).isEqualTo(ADMIN_ID);
            assertThat(other.getHandledAt()).isEqualTo(NOW);
            assertThat(other.getNote()).isEqualTo("묶어서 처리");
            assertThat(other.getSuspensionId()).isEqualTo(NEW_SUSPENSION_ID);
        }
        // 정지와 삭제는 한 번만 한다.
        verify(suspensionRepository, org.mockito.Mockito.times(1)).saveAndFlush(any());
        verify(postService, org.mockito.Mockito.times(1)).removeByAdmin(POST_ID);
    }

    @Test
    void 기각하면_같은_대상의_다른_대기_중_신고도_기각으로_닫는다() {
        Report fromCarol = userReport(60, 3, TARGET_USER_ID);
        when(reportRepository.findOthersOnSameTargetForUpdate(
                ReportTargetType.USER, TARGET_USER_ID, ReportStatus.PENDING, USER_REPORT_ID)).thenReturn(List.of(fromCarol));

        service.resolve(ADMIN_ID, USER_REPORT_ID, decision("DISMISS"));

        assertThat(fromCarol.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(fromCarol.getDecision()).isEqualTo(ReportDecision.DISMISS);
        assertThat(fromCarol.getSuspensionId()).isNull();
    }

    @Test
    void 이미_처리된_신고는_다시_처리할_수_없다() {
        postReport.handle(ReportDecision.DISMISS, 98L, "먼저 처리", null, NOW.minusSeconds(60));
        commentReport.handle(ReportDecision.DELETE_CONTENT, 98L, null, null, NOW.minusSeconds(60));

        for (Long reportId : new Long[]{POST_REPORT_ID, COMMENT_REPORT_ID}) {
            assertThatThrownBy(() -> service.resolve(ADMIN_ID, reportId, decision("SUSPEND_PERMANENT")))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("이미 처리된 신고입니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.REPORT_ALREADY_HANDLED);
        }

        assertThat(postReport.getDecision()).isEqualTo(ReportDecision.DISMISS);
        assertThat(postReport.getHandledBy()).isEqualTo(98L);
        assertThat(postReport.getNote()).isEqualTo("먼저 처리");
        verify(userReader, never()).getUserForUpdate(any());
        verify(suspensionRepository, never()).saveAndFlush(any());
        verify(reportRepository, never()).findOthersOnSameTargetForUpdate(any(), any(), any(), any());
        verifyNoInteractions(postService, commentService);
    }

    @Test
    void 없는_신고는_처리할_수_없다() {
        when(reportRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve(ADMIN_ID, 404L, decision("DISMISS")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.REPORT_NOT_FOUND);
    }

    @Test
    void 모르는_결정과_너무_긴_사유나_메모는_신고를_읽기도_전에_거부한다() {
        ReportResolveAppRequest[] invalid = {
                decision(null),
                decision(" "),
                decision("BAN"),
                new ReportResolveAppRequest("SUSPEND_PERMANENT", null, null, "가".repeat(201), null),
                new ReportResolveAppRequest("DISMISS", null, null, null, "가".repeat(301)),
        };

        for (ReportResolveAppRequest request : invalid) {
            assertThatThrownBy(() -> service.resolve(ADMIN_ID, POST_REPORT_ID, request))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_REPORT_DECISION);
        }

        assertThat(postReport.isPending()).isTrue();
        verifyNoInteractions(reportRepository, suspensionRepository, userReader, postService, commentService);
    }

    @Test
    void 사유는_200자_메모는_300자까지_받고_비어_있으면_없는_것으로_본다() {
        service.resolve(ADMIN_ID, POST_REPORT_ID,
                new ReportResolveAppRequest("SUSPEND_PERMANENT", null, null, " " + "가".repeat(200) + " ", " " + "나".repeat(300) + " "));
        service.resolve(ADMIN_ID, COMMENT_REPORT_ID, new ReportResolveAppRequest("DISMISS", null, null, "  ", "  "));

        assertThat(savedSuspension().getReason()).hasSize(200);
        assertThat(postReport.getNote()).hasSize(300);
        assertThat(commentReport.getNote()).isNull();
    }

    /* 신고 목록 */

    @Test
    void 신고_목록은_조건을_생략하면_검토를_기다리는_것만_최신순으로_준다() {
        when(reportRepository.findLatestByStatus(ReportStatus.PENDING, Long.MAX_VALUE, PageRequest.of(0, 3)))
                .thenReturn(List.of(userReport, commentReport, postReport));
        when(reportRepository.countByStatus(ReportStatus.PENDING)).thenReturn(12L);

        for (String status : new String[]{null, " ", "pending"}) {
            ReportPageAppResponse response = service.getReports(status, PageQuery.first(2));

            assertThat(response.reports()).extracting(ReportAppResponse::id).containsExactly(USER_REPORT_ID, COMMENT_REPORT_ID);
            assertThat(response.nextCursor()).isEqualTo(String.valueOf(COMMENT_REPORT_ID));
            assertThat(response.pendingCount()).isEqualTo(12);
            // 목록에서는 정지 기록을 싣지 않는다.
            assertThat(response.reports()).allSatisfy(report -> assertThat(report.suspensionHistory()).isNull());
        }
    }

    @Test
    void 신고_목록을_상태로_거르거나_모두_읽고_커서_다음부터_이어_읽는다() {
        postReport.handle(ReportDecision.DELETE_CONTENT, ADMIN_ID, null, null, NOW);
        when(reportRepository.findLatestByStatus(ReportStatus.RESOLVED, 60L, PageRequest.of(0, 21))).thenReturn(List.of(postReport));
        when(reportRepository.findLatest(Long.MAX_VALUE, PageRequest.of(0, 21))).thenReturn(List.of(userReport, postReport));
        when(reportRepository.countByStatus(ReportStatus.PENDING)).thenReturn(1L);

        ReportPageAppResponse resolved = service.getReports(" resolved ", new PageQuery("60", 20));
        ReportPageAppResponse all = service.getReports("all", PageQuery.first(20));

        assertThat(resolved.reports()).extracting(ReportAppResponse::status).containsExactly("RESOLVED");
        assertThat(resolved.nextCursor()).isNull();
        assertThat(all.reports()).extracting(ReportAppResponse::id).containsExactly(USER_REPORT_ID, POST_REPORT_ID);
        assertThat(all.pendingCount()).isEqualTo(1);
        // 상태로 거른 조회는 RESOLVED 한 번뿐이다. 모두 읽을 때는 상태 조건 없이 읽는다.
        verify(reportRepository, org.mockito.Mockito.times(1)).findLatestByStatus(any(), anyLong(), any());
        verify(reportRepository, org.mockito.Mockito.times(1)).findLatest(anyLong(), any());
    }

    @Test
    void 모르는_상태로는_신고_목록을_읽을_수_없다() {
        assertThatThrownBy(() -> service.getReports("CLOSED", PageQuery.first(20)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
    }

    @Test
    void 신고_한_건을_자세히_보면_대상_사용자의_정지_기록도_함께_준다() {
        Suspension lifted = temporarySuspension(600, TARGET_USER_ID, 3, NOW.minus(Duration.ofDays(10)));
        Suspension current = permanentSuspension(601, TARGET_USER_ID, NOW.minus(Duration.ofDays(1)));
        when(reportRepository.findById(POST_REPORT_ID)).thenReturn(Optional.of(postReport));
        when(reportRepository.findById(404L)).thenReturn(Optional.empty());
        when(suspensionRepository.findByUserIdOrderByIdDesc(TARGET_USER_ID)).thenReturn(List.of(current, lifted));

        ReportAppResponse response = service.getReport(POST_REPORT_ID);

        assertThat(response.id()).isEqualTo(POST_REPORT_ID);
        assertThat(response.suspensionHistory()).extracting(SuspensionAppResponse::id).containsExactly(601L, 600L);
        assertThat(response.suspensionHistory()).extracting(SuspensionAppResponse::active).containsExactly(true, false);
        assertThatThrownBy(() -> service.getReport(404L))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.REPORT_NOT_FOUND);
    }

    /* 정지 목록과 해제 */

    @Test
    void 정지_목록은_조건을_생략하면_지금_효력이_있는_것만_준다() {
        Suspension first = permanentSuspension(601, TARGET_USER_ID, NOW);
        Suspension second = temporarySuspension(600, 3L, 7, NOW);
        Suspension third = temporarySuspension(599, 4L, 7, NOW);
        when(suspensionRepository.findLatestActive(NOW, Long.MAX_VALUE, PageRequest.of(0, 3)))
                .thenReturn(List.of(first, second, third));

        for (String status : new String[]{null, "", "active"}) {
            SuspensionPageAppResponse response = service.getSuspensions(status, PageQuery.first(2));

            assertThat(response.suspensions()).extracting(SuspensionAppResponse::id).containsExactly(601L, 600L);
            assertThat(response.suspensions()).extracting(SuspensionAppResponse::type).containsExactly("PERMANENT", "TEMPORARY");
            assertThat(response.nextCursor()).isEqualTo("600");
        }
        verify(suspensionRepository, never()).findLatest(anyLong(), any());
    }

    @Test
    void 정지_목록을_모두_읽으면_끝났거나_해제된_것도_나온다() {
        Suspension ended = temporarySuspension(600, TARGET_USER_ID, 3, NOW.minus(Duration.ofDays(10)));
        when(suspensionRepository.findLatest(601L, PageRequest.of(0, 21))).thenReturn(List.of(ended));

        SuspensionPageAppResponse response = service.getSuspensions(" all ", new PageQuery("601", 20));

        assertThat(response.suspensions()).extracting(SuspensionAppResponse::active).containsExactly(false);
        assertThat(response.nextCursor()).isNull();
        verify(suspensionRepository, never()).findLatestActive(any(), anyLong(), any());
    }

    @Test
    void 모르는_조건으로는_정지_목록을_읽을_수_없다() {
        assertThatThrownBy(() -> service.getSuspensions("LIFTED", PageQuery.first(20)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
    }

    @Test
    void 정지를_해제하면_누가_언제_해제했는지_적고_곧바로_효력이_없다() {
        Suspension suspension = permanentSuspension(601, TARGET_USER_ID, NOW.minus(Duration.ofDays(1)));
        when(suspensionRepository.findById(601L)).thenReturn(Optional.of(suspension));

        SuspensionAppResponse response = service.lift(ADMIN_ID, 601L);

        assertThat(suspension.getLiftedAt()).isEqualTo(NOW);
        assertThat(suspension.getLiftedBy()).isEqualTo(ADMIN_ID);
        assertThat(response.id()).isEqualTo(601L);
        assertThat(response.active()).isFalse();
        assertThat(response.liftedAt()).isEqualTo("2027-01-01T03:00:00Z");
        verify(suspensionRepository).flush();
    }

    @Test
    void 이미_해제된_정지를_또_해제해도_성공이고_처음_기록이_그대로다() {
        Suspension suspension = permanentSuspension(601, TARGET_USER_ID, NOW.minus(Duration.ofDays(2)));
        suspension.lift(98L, NOW.minus(Duration.ofDays(1)));
        when(suspensionRepository.findById(601L)).thenReturn(Optional.of(suspension));

        SuspensionAppResponse response = service.lift(ADMIN_ID, 601L);

        assertThat(response.active()).isFalse();
        assertThat(response.liftedAt()).isEqualTo("2026-12-31T03:00:00Z");
        assertThat(suspension.getLiftedBy()).isEqualTo(98L);
    }

    @Test
    void 없는_정지는_해제할_수_없다() {
        when(suspensionRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.lift(ADMIN_ID, 404L))
                .isInstanceOf(MockBitException.class)
                .hasMessage("존재하지 않는 정지 기록입니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUSPENSION_NOT_FOUND);
    }
}
