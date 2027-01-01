package com.example.mockbit.community;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.application.ReportService;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static com.example.mockbit.community.CommunityFixtures.comment;
import static com.example.mockbit.community.CommunityFixtures.permanentSuspension;
import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.temporarySuspension;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReportServiceTest {

    private static final Long REPORTER_ID = 1L;
    private static final Long AUTHOR_ID = 2L;
    private static final Long POST_ID = 10L;
    private static final Long COMMENT_ID = 100L;
    private static final Long NEW_REPORT_ID = 55L;

    private ReportRepository reportRepository;
    private PostRepository postRepository;
    private CommentRepository commentRepository;
    private UserReader userReader;
    private CommunityGuard communityGuard;
    private ReportService service;

    @BeforeEach
    void setUp() {
        reportRepository = mock(ReportRepository.class);
        postRepository = mock(PostRepository.class);
        commentRepository = mock(CommentRepository.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        service = new ReportService(reportRepository, postRepository, commentRepository, userReader, communityGuard);

        when(postRepository.findById(POST_ID)).thenReturn(Optional.of(post(POST_ID, AUTHOR_ID, "광고입니다 클릭하세요")));
        // 댓글은 REPORTER_ID가 쓴 다른 글(20번)에 AUTHOR_ID가 달았다.
        when(commentRepository.findById(COMMENT_ID))
                .thenReturn(Optional.of(comment(COMMENT_ID, 20, AUTHOR_ID, null, "욕설이 담긴 댓글")));
        when(userReader.exists(AUTHOR_ID)).thenReturn(true);
        when(userReader.exists(REPORTER_ID)).thenReturn(true);
        // 저장하면 번호가 붙는다.
        when(reportRepository.save(any(Report.class))).thenAnswer(invocation -> {
            Report saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", NEW_REPORT_ID);
            return saved;
        });
    }

    private Report savedReport() {
        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reportRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void 글을_신고하면_글쓴이와_신고_당시의_내용을_함께_적어_접수한다() {
        ReportCreatedAppResponse response = service.report(
                REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "SPAM", "  같은 광고를 계속 올려요  "));

        Report report = savedReport();
        assertThat(report.getReporterId()).isEqualTo(REPORTER_ID);
        assertThat(report.getTargetType()).isEqualTo(ReportTargetType.POST);
        assertThat(report.getTargetId()).isEqualTo(POST_ID);
        assertThat(report.getTargetUserId()).isEqualTo(AUTHOR_ID);
        assertThat(report.getPostId()).isEqualTo(POST_ID);
        assertThat(report.getContentSnapshot()).isEqualTo("광고입니다 클릭하세요");
        assertThat(report.getReason()).isEqualTo(ReportReason.SPAM);
        assertThat(report.getDetail()).isEqualTo("같은 광고를 계속 올려요");
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(report.isPending()).isTrue();
        assertThat(report.getDecision()).isNull();
        assertThat(report.getHandledBy()).isNull();
        assertThat(response).isEqualTo(new ReportCreatedAppResponse(NEW_REPORT_ID));
    }

    @Test
    void 댓글을_신고하면_댓글을_쓴_사람과_그_댓글이_달린_글과_내용을_적는다() {
        service.report(REPORTER_ID, new ReportCreateAppRequest("COMMENT", COMMENT_ID, "ABUSE", null));

        Report report = savedReport();
        assertThat(report.getTargetType()).isEqualTo(ReportTargetType.COMMENT);
        assertThat(report.getTargetId()).isEqualTo(COMMENT_ID);
        assertThat(report.getTargetUserId()).isEqualTo(AUTHOR_ID);
        assertThat(report.getPostId()).isEqualTo(20L);
        assertThat(report.getContentSnapshot()).isEqualTo("욕설이 담긴 댓글");
        assertThat(report.getReason()).isEqualTo(ReportReason.ABUSE);
        assertThat(report.getDetail()).isNull();
    }

    @Test
    void 사용자를_신고하면_글과_내용_없이_그_사용자만_적는다() {
        service.report(REPORTER_ID, new ReportCreateAppRequest("USER", AUTHOR_ID, "FRAUD", "   "));

        Report report = savedReport();
        assertThat(report.getTargetType()).isEqualTo(ReportTargetType.USER);
        assertThat(report.getTargetId()).isEqualTo(AUTHOR_ID);
        assertThat(report.getTargetUserId()).isEqualTo(AUTHOR_ID);
        assertThat(report.getPostId()).isNull();
        assertThat(report.getContentSnapshot()).isNull();
        assertThat(report.getDetail()).isNull();
    }

    @Test
    void 대상_종류와_사유는_대소문자와_앞뒤_공백을_가리지_않는다() {
        service.report(REPORTER_ID, new ReportCreateAppRequest(" post ", POST_ID, " other ", null));

        Report report = savedReport();
        assertThat(report.getTargetType()).isEqualTo(ReportTargetType.POST);
        assertThat(report.getReason()).isEqualTo(ReportReason.OTHER);
    }

    @Test
    void 신고하는_사람의_행을_잠근_뒤에_대상을_읽는다() {
        service.report(REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "SPAM", null));

        InOrder order = inOrder(userReader, postRepository, reportRepository);
        order.verify(userReader).getMemberForUpdate(REPORTER_ID);
        order.verify(postRepository).findById(POST_ID);
        order.verify(reportRepository).save(any(Report.class));
    }

    @Test
    void 모르는_대상_종류와_사유와_빠진_대상_번호는_아무것도_읽지_않고_거부한다() {
        ReportCreateAppRequest[] invalid = {
                new ReportCreateAppRequest("THREAD", POST_ID, "SPAM", null),
                new ReportCreateAppRequest(null, POST_ID, "SPAM", null),
                new ReportCreateAppRequest("  ", POST_ID, "SPAM", null),
                new ReportCreateAppRequest("POST", POST_ID, "BORING", null),
                new ReportCreateAppRequest("POST", POST_ID, null, null),
                new ReportCreateAppRequest("POST", POST_ID, "", null),
                new ReportCreateAppRequest("POST", null, "SPAM", null),
        };

        for (ReportCreateAppRequest request : invalid) {
            assertThatThrownBy(() -> service.report(REPORTER_ID, request))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("올바르지 않은 신고입니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_REPORT);
        }

        verifyNoInteractions(userReader, postRepository, commentRepository, reportRepository);
    }

    @Test
    void 자세한_내용은_300자까지_받는다() {
        assertThat(Report.MAX_DETAIL_LENGTH).isEqualTo(300);
        assertThatThrownBy(() -> service.report(
                REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "SPAM", "가".repeat(301))))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_REPORT);
        verifyNoInteractions(userReader, reportRepository);

        // 앞뒤 공백은 글자 수에 세지 않는다.
        service.report(REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "SPAM", "  " + "가".repeat(300) + "  "));

        assertThat(savedReport().getDetail()).hasSize(300);
    }

    @Test
    void 없는_글과_댓글과_사용자는_신고할_수_없다() {
        when(postRepository.findById(404L)).thenReturn(Optional.empty());
        when(commentRepository.findById(404L)).thenReturn(Optional.empty());
        when(userReader.exists(404L)).thenReturn(false);

        for (String targetType : new String[]{"POST", "COMMENT", "USER"}) {
            assertThatThrownBy(() -> service.report(REPORTER_ID, new ReportCreateAppRequest(targetType, 404L, "SPAM", null)))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("신고할 대상을 찾을 수 없습니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.REPORT_TARGET_NOT_FOUND);
        }

        verify(reportRepository, never()).save(any());
    }

    @Test
    void 자기_자신과_자기가_쓴_글과_댓글은_신고할_수_없다() {
        ReportCreateAppRequest[] mine = {
                new ReportCreateAppRequest("USER", AUTHOR_ID, "SPAM", null),
                new ReportCreateAppRequest("POST", POST_ID, "SPAM", null),
                new ReportCreateAppRequest("COMMENT", COMMENT_ID, "SPAM", null),
        };

        for (ReportCreateAppRequest request : mine) {
            assertThatThrownBy(() -> service.report(AUTHOR_ID, request))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("자기 자신은 신고할 수 없습니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.CANNOT_REPORT_SELF);
        }

        verify(reportRepository, never()).save(any());
    }

    @Test
    void 같은_대상에_낸_신고가_아직_검토를_기다리고_있으면_또_낼_수_없다() {
        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                REPORTER_ID, ReportTargetType.POST, POST_ID, ReportStatus.PENDING)).thenReturn(true);

        assertThatThrownBy(() -> service.report(REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "ABUSE", null)))
                .isInstanceOf(MockBitException.class)
                .hasMessage("이미 신고한 대상입니다. 처리 결과를 기다려주세요.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_REPORTED);

        verify(reportRepository, never()).save(any());
    }

    @Test
    void 같은_번호여도_종류가_다른_대상은_따로_신고할_수_있다() {
        // 10번 글에 낸 신고가 대기 중이어도, 10번 사용자를 신고하는 데는 걸리지 않는다.
        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                REPORTER_ID, ReportTargetType.POST, POST_ID, ReportStatus.PENDING)).thenReturn(true);
        when(userReader.exists(POST_ID)).thenReturn(true);

        service.report(REPORTER_ID, new ReportCreateAppRequest("USER", POST_ID, "SPAM", null));

        assertThat(savedReport().getTargetType()).isEqualTo(ReportTargetType.USER);
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_신고할_수_없다() {
        when(userReader.getMemberForUpdate(REPORTER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.report(REPORTER_ID, new ReportCreateAppRequest("POST", POST_ID, "SPAM", null)))
                .isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(postRepository, reportRepository);
    }

    @Test
    void 정지가_없으면_내_정지_상태는_정지_아님이다() {
        when(communityGuard.currentSuspension(REPORTER_ID)).thenReturn(Optional.empty());

        assertThat(service.getMySuspension(REPORTER_ID)).isEqualTo(new MySuspensionAppResponse(false, false, null, null));
        verify(userReader).getMember(REPORTER_ID);
    }

    @Test
    void 일시_정지_중이면_끝나는_시각과_사유를_알려_준다() {
        Instant startsAt = Instant.parse("2027-01-01T03:00:00Z");
        when(communityGuard.currentSuspension(REPORTER_ID))
                .thenReturn(Optional.of(temporarySuspension(1, REPORTER_ID, 7, startsAt)));

        assertThat(service.getMySuspension(REPORTER_ID))
                .isEqualTo(new MySuspensionAppResponse(true, false, "2027-01-08T03:00:00Z", "도배"));
    }

    @Test
    void 영구_정지면_끝나는_시각_없이_영구라고_알려_준다() {
        when(communityGuard.currentSuspension(REPORTER_ID))
                .thenReturn(Optional.of(permanentSuspension(1, REPORTER_ID, Instant.parse("2027-01-01T03:00:00Z"))));

        assertThat(service.getMySuspension(REPORTER_ID)).isEqualTo(new MySuspensionAppResponse(true, true, null, "사기"));
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_정지_상태를_볼_수_없다() {
        when(userReader.getMember(REPORTER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.getMySuspension(REPORTER_ID)).isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(communityGuard);
    }
}
