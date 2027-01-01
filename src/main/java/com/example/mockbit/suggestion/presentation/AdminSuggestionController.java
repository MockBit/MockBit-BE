package com.example.mockbit.suggestion.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.SuggestionAdminService;
import com.example.mockbit.suggestion.application.response.SuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionPageAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자의 건의 열람.
 * /api/admin 아래의 주소는 AdminInterceptor가 관리자인지 먼저 확인한다. 관리자가 아니면 403이다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/suggestions")
public class AdminSuggestionController {

    private final SuggestionAdminService suggestionAdminService;

    @GetMapping
    public ResponseEntity<SuggestionPageAppResponse> suggestions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size
    ) {
        return ResponseEntity.ok(suggestionAdminService.getSuggestions(status, PageQuery.of(cursor, size)));
    }

    @GetMapping("/{suggestionId}")
    public ResponseEntity<SuggestionAppResponse> suggestion(@PathVariable Long suggestionId) {
        return ResponseEntity.ok(suggestionAdminService.getSuggestion(suggestionId));
    }

    @PostMapping("/{suggestionId}/read")
    public ResponseEntity<SuggestionAppResponse> read(@Login Long adminId, @PathVariable Long suggestionId) {
        return ResponseEntity.ok(suggestionAdminService.markRead(adminId, suggestionId));
    }
}
