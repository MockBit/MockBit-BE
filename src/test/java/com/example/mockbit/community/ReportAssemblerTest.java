package com.example.mockbit.community;

import com.example.mockbit.community.application.ReportAssembler;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.application.response.ReportAppResponse;
import com.example.mockbit.community.application.response.ReportReasonsAppResponse;
import com.example.mockbit.community.application.response.SuspensionAppResponse;
import com.example.mockbit.community.domain.Comment;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportDecision;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.mockbit.community.CommunityFixtures.admin;
import static com.example.mockbit.community.CommunityFixtures.comment;
import static com.example.mockbit.community.CommunityFixtures.commentReport;
import static com.example.mockbit.community.CommunityFixtures.permanentSuspension;
import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.postImage;
import static com.example.mockbit.community.CommunityFixtures.postReport;
import static com.example.mockbit.community.CommunityFixtures.temporarySuspension;
import static com.example.mockbit.community.CommunityFixtures.user;
import static com.example.mockbit.community.CommunityFixtures.userReport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReportAssemblerTest {

    private static final Instant NOW = Instant.parse("2027-01-01T03:00:00Z");
    private static final Long ALICE = 1L;
    private static final Long BOB = 2L;
    private static final Long CAROL = 3L;
    private static final Long ADMIN_ID = 99L;

    private UserReader userReader;
    private ReportRepository reportRepository;
    private SuspensionRepository suspensionRepository;
    private PostRepository postRepository;
    private CommentRepository commentRepository;
    private PostImageRepository postImageRepository;
    private ReportAssembler assembler;

    private final Map<Long, User> users = new HashMap<>();
    private final Post bobsPost = post(10, BOB, "광고입니다");
    private final Comment bobsComment = comment(100, 20, BOB, null, "욕설");

    @BeforeEach
    void setUp() {
        userReader = mock(UserReader.class);
        reportRepository = mock(ReportRepository.class);
        suspensionRepository = mock(SuspensionRepository.class);
        postRepository = mock(PostRepository.class);
        commentRepository = mock(CommentRepository.class);
        postImageRepository = mock(PostImageRepository.class);
        assembler = new ReportAssembler(userReader, reportRepository, suspensionRepository, postRepository,
                commentRepository, postImageRepository, Clock.fixed(NOW, ZoneId.of("Asia/Seoul")));

        users.put(ALICE, user(ALICE, "앨리스"));
        users.put(BOB, user(BOB, "바비"));
        users.put(CAROL, user(CAROL, "캐롤"));
        users.put(ADMIN_ID, admin(ADMIN_ID, "운영자"));
        // 찾는 사용자 가운데 있는 사람만 돌려준다.
        when(userReader.findAllByIds(anyCollection())).thenAnswer(invocation -> {
            Map<Long, User> found = new HashMap<>();
            for (Object id : invocation.<java.util.Collection<?>>getArgument(0)) {
                if (users.containsKey(id)) {
                    found.put((Long) id, users.get(id));
                }
            }
            return found;
        });
    }

    @Test
    void 신고에_신고한_사람과_대상_사용자와_받은_신고_수와_지금의_정지를_붙인다() {
        Report report = postReport(50, ALICE, bobsPost);
        Suspension current = temporarySuspension(600, BOB, 7, NOW.minus(Duration.ofDays(1)));
        when(reportRepository.countByTargetUserIds(Set.of(BOB))).thenReturn(List.<Object[]>of(new Object[]{BOB, 4L}));
        when(suspensionRepository.findActiveByUserIds(Set.of(BOB), NOW)).thenReturn(List.of(current));
        when(postRepository.findAllById(Set.of(10L))).thenReturn(List.of(bobsPost));

        ReportAppResponse response = assembler.assemble(List.of(report)).get(0);

        assertThat(response.id()).isEqualTo(50L);
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.targetType()).isEqualTo("POST");
        assertThat(response.targetId()).isEqualTo(10L);
        assertThat(response.postId()).isEqualTo(10L);
        assertThat(response.reason()).isEqualTo("SPAM");
        assertThat(response.reasonLabel()).isEqualTo("스팸·광고");
        assertThat(response.contentSnapshot()).isEqualTo("광고입니다");
        assertThat(response.targetExists()).isTrue();
        assertThat(response.createdAt()).isEqualTo("2026-12-31T03:00:00Z");
        assertThat(response.reporter()).isEqualTo(new PostAuthorAppResponse(ALICE, "앨리스", null));
        assertThat(response.targetUser()).isEqualTo(new PostAuthorAppResponse(BOB, "바비", null));
        assertThat(response.targetUserReportCount()).isEqualTo(4);
        assertThat(response.targetUserSuspension()).isEqualTo(new SuspensionAppResponse(
                600L, new PostAuthorAppResponse(BOB, "바비", null), "TEMPORARY", "도배",
                "2026-12-31T03:00:00Z", "2027-01-07T03:00:00Z", true, null,
                new PostAuthorAppResponse(ADMIN_ID, "운영자", null), null));
        assertThat(response.decision()).isNull();
        assertThat(response.handledAt()).isNull();
        assertThat(response.handledBy()).isNull();
        assertThat(response.note()).isNull();
        // 목록에서는 정지 기록을 싣지 않는다.
        assertThat(response.suspensionHistory()).isNull();
        verify(suspensionRepository, never()).findByUserIdOrderByIdDesc(any());
    }

    @Test
    void 처리된_신고에는_처리한_관리자와_결정과_메모를_붙인다() {
        Report report = postReport(50, ALICE, bobsPost);
        report.handle(ReportDecision.DELETE_CONTENT, ADMIN_ID, "광고 글 삭제", null, NOW.minusSeconds(60));

        ReportAppResponse response = assembler.assemble(List.of(report)).get(0);

        assertThat(response.status()).isEqualTo("RESOLVED");
        assertThat(response.decision()).isEqualTo("DELETE_CONTENT");
        assertThat(response.handledAt()).isEqualTo("2027-01-01T02:59:00Z");
        assertThat(response.handledBy()).isEqualTo(new PostAuthorAppResponse(ADMIN_ID, "운영자", null));
        assertThat(response.note()).isEqualTo("광고 글 삭제");
        // 지워진 글이라 더는 없다.
        assertThat(response.targetExists()).isFalse();
        assertThat(response.targetUserReportCount()).isZero();
        assertThat(response.targetUserSuspension()).isNull();
    }

    @Test
    void 대상이_아직_있는지는_글과_댓글과_사용자를_종류에_맞게_확인한다() {
        Report postExists = postReport(50, ALICE, bobsPost);
        Report postGone = postReport(51, ALICE, post(11, BOB, "지워진 글"));
        Report commentExists = commentReport(52, ALICE, bobsComment);
        Report commentGone = commentReport(53, ALICE, comment(101, 20, BOB, null, "지워진 댓글"));
        Report userExists = userReport(54, ALICE, CAROL);
        Report userGone = userReport(55, ALICE, 404L);
        when(postRepository.findAllById(Set.of(10L, 11L))).thenReturn(List.of(bobsPost));
        when(commentRepository.findAllById(Set.of(100L, 101L))).thenReturn(List.of(bobsComment));

        List<ReportAppResponse> responses = assembler.assemble(
                List.of(postExists, postGone, commentExists, commentGone, userExists, userGone));

        assertThat(responses).extracting(ReportAppResponse::id).containsExactly(50L, 51L, 52L, 53L, 54L, 55L);
        assertThat(responses).extracting(ReportAppResponse::targetExists)
                .containsExactly(true, false, true, false, true, false);
        // 같은 번호의 글과 댓글을 헷갈리지 않는다: 댓글 신고의 postId는 댓글이 달린 글이다.
        assertThat(responses.get(2).postId()).isEqualTo(20L);
        assertThat(responses.get(2).targetId()).isEqualTo(100L);
        // 탈퇴한 사용자는 비워 둔다.
        assertThat(responses.get(5).targetUser()).isNull();
        assertThat(responses.get(4).targetUser().nickname()).isEqualTo("캐롤");
    }

    @Test
    void 글_신고에는_아직_있는_글의_사진을_싣고_댓글_신고와_지워진_글에는_빈_목록을_싣는다() {
        Report postExists = postReport(50, ALICE, bobsPost);
        Report postGone = postReport(51, ALICE, post(11, BOB, "지워진 글"));
        // 신고된 댓글의 번호가 사진이 있는 글의 번호와 같아도 사진을 싣지 않는다.
        Report comment = commentReport(52, ALICE, comment(10, 20, BOB, null, "욕설"));
        when(postRepository.findAllById(Set.of(10L, 11L))).thenReturn(List.of(bobsPost));
        when(postImageRepository.findByPostIds(Set.of(10L))).thenReturn(List.of(
                postImage(10, 0, "a.jpg", 1600, 900), postImage(10, 1, "b.png", 300, 400)));

        List<ReportAppResponse> responses = assembler.assemble(List.of(postExists, postGone, comment));

        assertThat(responses.get(0).images()).containsExactly(
                new PostImageAppResponse("/api/post-images/a.jpg", 1600, 900),
                new PostImageAppResponse("/api/post-images/b.png", 300, 400));
        assertThat(responses.get(1).images()).isEmpty();
        assertThat(responses.get(2).images()).isEmpty();
        verify(postImageRepository, times(1)).findByPostIds(Set.of(10L));
    }

    @Test
    void 글이나_댓글_신고가_없으면_글과_댓글을_읽지_않는다() {
        assembler.assemble(List.of(userReport(54, ALICE, CAROL)));

        verifyNoInteractions(postRepository, commentRepository, postImageRepository);
    }

    @Test
    void 신고가_여러_건이어도_종류별로_한_번씩만_읽는다() {
        assembler.assemble(List.of(
                postReport(50, ALICE, bobsPost), postReport(51, CAROL, bobsPost), commentReport(52, ALICE, bobsComment)));

        verify(userReader, times(1)).findAllByIds(anyCollection());
        verify(reportRepository, times(1)).countByTargetUserIds(Set.of(BOB));
        verify(suspensionRepository, times(1)).findActiveByUserIds(Set.of(BOB), NOW);
        verify(postRepository, times(1)).findAllById(Set.of(10L));
        verify(commentRepository, times(1)).findAllById(Set.of(100L));
    }

    @Test
    void 지금의_정지가_여러_개면_영구_정지를_보여_준다() {
        Report report = userReport(54, ALICE, BOB);
        when(suspensionRepository.findActiveByUserIds(Set.of(BOB), NOW)).thenReturn(List.of(
                temporarySuspension(600, BOB, 30, NOW), permanentSuspension(601, BOB, NOW)));

        ReportAppResponse response = assembler.assemble(List.of(report)).get(0);

        assertThat(response.targetUserSuspension().id()).isEqualTo(601L);
        assertThat(response.targetUserSuspension().type()).isEqualTo("PERMANENT");
        assertThat(response.targetUserSuspension().endsAt()).isNull();
    }

    @Test
    void 사용자마다_자기_신고_수와_자기_정지만_붙는다() {
        when(reportRepository.countByTargetUserIds(Set.of(BOB, CAROL)))
                .thenReturn(List.of(new Object[]{BOB, 4L}, new Object[]{CAROL, 1L}));
        when(suspensionRepository.findActiveByUserIds(Set.of(BOB, CAROL), NOW))
                .thenReturn(List.of(permanentSuspension(601, CAROL, NOW)));

        List<ReportAppResponse> responses = assembler.assemble(
                List.of(userReport(54, ALICE, BOB), userReport(55, ALICE, CAROL)));

        assertThat(responses).extracting(ReportAppResponse::targetUserReportCount).containsExactly(4L, 1L);
        assertThat(responses.get(0).targetUserSuspension()).isNull();
        assertThat(responses.get(1).targetUserSuspension().id()).isEqualTo(601L);
    }

    @Test
    void 한_건을_자세히_보면_대상_사용자의_정지_기록을_최신순으로_모두_준다() {
        Suspension ended = temporarySuspension(598, BOB, 3, NOW.minus(Duration.ofDays(30)));
        Suspension lifted = permanentSuspension(599, BOB, NOW.minus(Duration.ofDays(10)));
        lifted.lift(ADMIN_ID, NOW.minus(Duration.ofDays(9)));
        Suspension current = temporarySuspension(600, BOB, 7, NOW.minus(Duration.ofDays(1)));
        when(suspensionRepository.findByUserIdOrderByIdDesc(BOB)).thenReturn(List.of(current, lifted, ended));
        when(suspensionRepository.findActiveByUserIds(Set.of(BOB), NOW)).thenReturn(List.of(current));

        ReportAppResponse response = assembler.assembleDetail(userReport(54, ALICE, BOB));

        assertThat(response.suspensionHistory()).extracting(SuspensionAppResponse::id).containsExactly(600L, 599L, 598L);
        assertThat(response.suspensionHistory()).extracting(SuspensionAppResponse::active).containsExactly(true, false, false);
        assertThat(response.suspensionHistory().get(1).liftedAt()).isEqualTo("2026-12-23T03:00:00Z");
        assertThat(response.suspensionHistory().get(1).type()).isEqualTo("PERMANENT");
        assertThat(response.suspensionHistory().get(2).endsAt()).isEqualTo("2026-12-05T03:00:00Z");
        assertThat(response.targetUserSuspension().id()).isEqualTo(600L);
    }

    @Test
    void 정지_기록이_없는_사용자를_자세히_보면_빈_기록을_준다() {
        when(suspensionRepository.findByUserIdOrderByIdDesc(BOB)).thenReturn(List.of());

        assertThat(assembler.assembleDetail(userReport(54, ALICE, BOB)).suspensionHistory()).isEmpty();
    }

    @Test
    void 신고가_없으면_아무것도_읽지_않는다() {
        assertThat(assembler.assemble(List.of())).isEmpty();
        assertThat(assembler.assembleSuspensions(List.of())).isEmpty();

        verifyNoInteractions(userReader, reportRepository, suspensionRepository, postRepository, commentRepository);
    }

    @Test
    void 정지_기록에_정지된_사용자와_정지한_관리자와_지금_효력이_있는지를_붙인다() {
        Suspension active = temporarySuspension(600, BOB, 7, NOW.minus(Duration.ofDays(1)));
        Suspension ended = temporarySuspension(599, CAROL, 3, NOW.minus(Duration.ofDays(3)));
        Suspension ofWithdrawn = permanentSuspension(598, 404L, NOW.minus(Duration.ofDays(5)));

        List<SuspensionAppResponse> responses = assembler.assembleSuspensions(List.of(active, ended, ofWithdrawn));

        assertThat(responses).extracting(SuspensionAppResponse::id).containsExactly(600L, 599L, 598L);
        assertThat(responses.get(0).user()).isEqualTo(new PostAuthorAppResponse(BOB, "바비", null));
        assertThat(responses.get(0).createdBy()).isEqualTo(new PostAuthorAppResponse(ADMIN_ID, "운영자", null));
        assertThat(responses.get(0).reason()).isEqualTo("도배");
        assertThat(responses.get(0).startsAt()).isEqualTo("2026-12-31T03:00:00Z");
        assertThat(responses.get(0).endsAt()).isEqualTo("2027-01-07T03:00:00Z");
        // 딱 끝나는 시각에는 이미 효력이 없다.
        assertThat(responses).extracting(SuspensionAppResponse::active).containsExactly(true, false, true);
        assertThat(responses.get(1).endsAt()).isEqualTo("2027-01-01T03:00:00Z");
        assertThat(responses.get(2).user()).isNull();
        assertThat(responses.get(2).type()).isEqualTo("PERMANENT");
        verify(userReader, times(1)).findAllByIds(anyCollection());
    }

    @Test
    void 고를_수_있는_신고_사유는_다섯_가지다() {
        assertThat(ReportReasonsAppResponse.all().reasons()).containsExactly(
                new ReportReasonsAppResponse.Item("SPAM", "스팸·광고"),
                new ReportReasonsAppResponse.Item("ABUSE", "욕설·비방"),
                new ReportReasonsAppResponse.Item("SEXUAL", "음란·선정성"),
                new ReportReasonsAppResponse.Item("FRAUD", "사기·허위 정보"),
                new ReportReasonsAppResponse.Item("OTHER", "기타"));
    }
}
