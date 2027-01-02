package com.example.mockbit.community.application;

import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.application.response.ReportAppResponse;
import com.example.mockbit.community.application.response.SuspensionAppResponse;
import com.example.mockbit.community.domain.Comment;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportTargetType;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 신고와 정지 기록에 관리자 화면이 검토에 쓰는 정보(관련 사용자, 받은 신고 수, 지금의 정지 상태, 대상이 아직 있는지, 신고된 글의 사진)를 붙인다.
 * 여러 건이어도 종류별로 한 번씩만 읽는다.
 */
@Component
@RequiredArgsConstructor
public class ReportAssembler {

    private final UserReader userReader;
    private final ReportRepository reportRepository;
    private final SuspensionRepository suspensionRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PostImageRepository postImageRepository;
    private final Clock clock;

    public List<ReportAppResponse> assemble(List<Report> reports) {
        return assemble(reports, false);
    }

    /**
     * 한 건을 자세히 볼 때는 대상 사용자의 정지 기록도 함께 준다.
     */
    public ReportAppResponse assembleDetail(Report report) {
        return assemble(List.of(report), true).get(0);
    }

    public List<SuspensionAppResponse> assembleSuspensions(List<Suspension> suspensions) {
        if (suspensions.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        Map<Long, User> users = userReader.findAllByIds(suspensions.stream()
                .flatMap(suspension -> Stream.of(suspension.getUserId(), suspension.getCreatedBy()))
                .collect(Collectors.toSet()));
        return suspensions.stream().map(suspension -> toResponse(suspension, users, now)).toList();
    }

    private List<ReportAppResponse> assemble(List<Report> reports, boolean withHistory) {
        if (reports.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        Set<Long> targetUserIds = reports.stream().map(Report::getTargetUserId).collect(Collectors.toSet());
        Map<Long, Long> reportCounts = CommentAssembler.toCounts(reportRepository.countByTargetUserIds(targetUserIds));
        Map<Long, List<Suspension>> activeSuspensions = suspensionRepository.findActiveByUserIds(targetUserIds, now)
                .stream().collect(Collectors.groupingBy(Suspension::getUserId));
        Map<Long, List<Suspension>> histories = withHistory
                ? targetUserIds.stream().collect(Collectors.toMap(
                        userId -> userId, suspensionRepository::findByUserIdOrderByIdDesc))
                : Map.of();

        Set<Long> userIds = new HashSet<>(targetUserIds);
        reports.forEach(report -> {
            userIds.add(report.getReporterId());
            if (report.getHandledBy() != null) {
                userIds.add(report.getHandledBy());
            }
        });
        Stream.concat(activeSuspensions.values().stream(), histories.values().stream())
                .flatMap(List::stream)
                .forEach(suspension -> userIds.add(suspension.getCreatedBy()));
        Map<Long, User> users = userReader.findAllByIds(userIds);

        Set<Long> existingPostIds = existingIds(reports, ReportTargetType.POST).isEmpty() ? Set.of()
                : postRepository.findAllById(existingIds(reports, ReportTargetType.POST)).stream()
                        .map(Post::getId).collect(Collectors.toSet());
        Set<Long> existingCommentIds = existingIds(reports, ReportTargetType.COMMENT).isEmpty() ? Set.of()
                : commentRepository.findAllById(existingIds(reports, ReportTargetType.COMMENT)).stream()
                        .map(Comment::getId).collect(Collectors.toSet());
        // 사진은 글과 함께 지워지므로, 아직 있는 글의 지금 사진만 보여 줄 수 있다.
        Map<Long, List<PostImageAppResponse>> postImages = existingPostIds.isEmpty() ? Map.of()
                : PostImageAppResponse.byPost(postImageRepository.findByPostIds(existingPostIds));

        return reports.stream().map(report -> {
            Long targetUserId = report.getTargetUserId();
            boolean targetExists = switch (report.getTargetType()) {
                case POST -> existingPostIds.contains(report.getTargetId());
                case COMMENT -> existingCommentIds.contains(report.getTargetId());
                case USER -> users.containsKey(targetUserId);
            };
            SuspensionAppResponse current = CommunityGuard
                    .strongest(activeSuspensions.getOrDefault(targetUserId, List.of()))
                    .map(suspension -> toResponse(suspension, users, now))
                    .orElse(null);
            List<SuspensionAppResponse> history = withHistory
                    ? histories.getOrDefault(targetUserId, List.of()).stream()
                            .map(suspension -> toResponse(suspension, users, now)).toList()
                    : null;
            List<PostImageAppResponse> images = report.getTargetType() == ReportTargetType.POST
                    ? postImages.getOrDefault(report.getTargetId(), List.of())
                    : List.of();
            return ReportAppResponse.of(
                    report,
                    images,
                    targetExists,
                    person(users, report.getReporterId()),
                    person(users, targetUserId),
                    reportCounts.getOrDefault(targetUserId, 0L),
                    current,
                    person(users, report.getHandledBy()),
                    history);
        }).toList();
    }

    private Set<Long> existingIds(List<Report> reports, ReportTargetType type) {
        return reports.stream()
                .filter(report -> report.getTargetType() == type)
                .map(Report::getTargetId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private SuspensionAppResponse toResponse(Suspension suspension, Map<Long, User> users, Instant now) {
        return SuspensionAppResponse.of(
                suspension, person(users, suspension.getUserId()), person(users, suspension.getCreatedBy()), now);
    }

    /**
     * 탈퇴해서 없는 사용자면 null
     */
    private PostAuthorAppResponse person(Map<Long, User> users, Long userId) {
        User user = userId == null ? null : users.get(userId);
        return user == null ? null : PostAuthorAppResponse.of(user);
    }
}
