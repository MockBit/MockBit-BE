package com.example.mockbit.suggestion.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.SuggestionService;
import com.example.mockbit.suggestion.application.request.SuggestionCreateAppRequest;
import com.example.mockbit.suggestion.application.response.MySuggestionPageAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCategoriesAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCreatedAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사용자가 운영자에게 보내는 건의.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/suggestions")
public class SuggestionController {

    private final SuggestionService suggestionService;

    /**
     * 고를 수 있는 건의 종류와 글자 수·하루 한도. 로그인 없이 부를 수 있다.
     */
    @GetMapping("/categories")
    public ResponseEntity<SuggestionCategoriesAppResponse> categories() {
        return ResponseEntity.ok(suggestionService.getCategories());
    }

    @PostMapping
    public ResponseEntity<SuggestionCreatedAppResponse> submit(
            @Login Long userId, @RequestBody SuggestionCreateAppRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(suggestionService.submit(userId, request));
    }

    /**
     * 본인이 보낸 건의. 최근에 보낸 것부터.
     */
    @GetMapping("/me")
    public ResponseEntity<MySuggestionPageAppResponse> mine(
            @Login Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size
    ) {
        return ResponseEntity.ok(suggestionService.getMine(userId, PageQuery.of(cursor, size)));
    }
}
