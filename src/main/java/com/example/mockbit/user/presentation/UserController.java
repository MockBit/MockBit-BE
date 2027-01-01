package com.example.mockbit.user.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.auth.infrastructure.AccessTokenCookie;
import com.example.mockbit.common.properties.CookieProperties;
import com.example.mockbit.user.application.ProfileImageService;
import com.example.mockbit.user.application.UserService;
import com.example.mockbit.user.application.request.DefaultProfileImageAppRequest;
import com.example.mockbit.user.application.request.NicknameChangeAppRequest;
import com.example.mockbit.user.application.request.PasswordChangeAppRequest;
import com.example.mockbit.user.application.request.UserJoinAppRequest;
import com.example.mockbit.user.application.request.UserLoginAppRequest;
import com.example.mockbit.user.application.request.UserUpdateAppRequest;
import com.example.mockbit.user.application.request.UserWithdrawAppRequest;
import com.example.mockbit.user.application.response.DefaultProfileImagesAppResponse;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.application.response.UserAppResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
@EnableConfigurationProperties({CookieProperties.class})
public class UserController {

    private final UserService userService;
    private final ProfileImageService profileImageService;
    private final AuthService authService;
    private final CookieProperties cookieProperties;

    @PostMapping
    public ResponseEntity<Long> createUser(
            @Valid @RequestBody UserJoinAppRequest request
    ) {
        Long id = userService.join(request);
        return ResponseEntity.ok(id);
    }

    @GetMapping("/check-id")
    public ResponseEntity<Map<String, Boolean>> checkUserId(@RequestParam String userid) {
        Map<String, Boolean> response = new HashMap<>();
        response.put("available", userService.isUseridAvailable(userid));
        return ResponseEntity.ok(response);
    }

    /**
     * 가입 화면이 닉네임 칸을 미리 채울 때 쓴다. 로그인 없이 부를 수 있다.
     */
    @GetMapping("/random-nickname")
    public ResponseEntity<Map<String, String>> randomNickname() {
        return ResponseEntity.ok(Map.of("nickname", userService.generateNickname()));
    }

    /**
     * 고를 수 있는 기본 프로필 사진(동물)과 배경 색상 목록. 로그인 없이 부를 수 있다.
     */
    @GetMapping("/default-profile-images")
    public ResponseEntity<DefaultProfileImagesAppResponse> defaultProfileImages() {
        return ResponseEntity.ok(DefaultProfileImagesAppResponse.all());
    }

    @GetMapping("/check-nickname")
    public ResponseEntity<Map<String, Boolean>> checkNickname(@RequestParam String nickname) {
        Map<String, Boolean> response = new HashMap<>();
        response.put("available", userService.isNicknameAvailable(nickname));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/login")
    public ResponseEntity<Void> login(@Valid @RequestBody UserLoginAppRequest request) {
        String token = userService.login(request);
        ResponseCookie responseCookie = createResponseCookie(token);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, responseCookie.toString())
                .build();
    }

    /**
     * 이 기기의 로그인을 서버에서도 끝내고 쿠키를 지운다. 다른 기기의 로그인은 그대로다.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = "accessToken", required = false) String token,
            HttpServletResponse response
    ) {
        authService.logout(token);
        ResponseCookie expiredCookie = expireCookie();
        response.setHeader(HttpHeaders.SET_COOKIE, expiredCookie.toString());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserAppResponse> getUser(@PathVariable Long id) {
        UserAppResponse user = userService.findById(id);
        return ResponseEntity.ok(user);
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> checkLoginStatus(
            @CookieValue(name = "accessToken", required = false) String token,
            @Login Long userId
    ) {
        Map<String, Object> response = new HashMap<>();
        response.put("isLoggedIn", userService.isLoggedIn(token, userId));
        if (userId != null) {
            response.put("userId", userId);
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<MyInfoAppResponse> myInfo(@Login Long userId) {
        return ResponseEntity.ok(userService.getMyInfo(userId));
    }

    @PutMapping("/me/nickname")
    public ResponseEntity<MyInfoAppResponse> changeNickname(
            @Login Long userId,
            @RequestBody NicknameChangeAppRequest request
    ) {
        return ResponseEntity.ok(userService.changeNickname(userId, request.nickname()));
    }

    /**
     * 프로필 사진 등록·변경. 파일은 multipart/form-data의 file 항목으로 보낸다.
     */
    @PutMapping("/me/profile-image")
    public ResponseEntity<MyInfoAppResponse> uploadProfileImage(
            @Login Long userId,
            @RequestPart(value = "file", required = false) MultipartFile file
    ) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_EMPTY);
        }
        return ResponseEntity.ok(profileImageService.upload(userId, file.getSize(), file.getBytes()));
    }

    /**
     * 기본 프로필 사진(동물) 가운데 하나로 바꾼다. 배경 색상도 함께 고를 수 있다.
     */
    @PutMapping("/me/profile-image/default")
    public ResponseEntity<MyInfoAppResponse> chooseDefaultProfileImage(
            @Login Long userId,
            @RequestBody DefaultProfileImageAppRequest request
    ) {
        return ResponseEntity.ok(profileImageService.chooseDefault(userId, request.key(), request.color()));
    }

    /**
     * 프로필 사진을 지운다. 사진이 없으면 화면은 닉네임 첫 글자로 프로필을 그린다.
     */
    @DeleteMapping("/me/profile-image")
    public ResponseEntity<MyInfoAppResponse> removeProfileImage(@Login Long userId) {
        return ResponseEntity.ok(profileImageService.remove(userId));
    }

    /**
     * 비밀번호를 바꾸면 이 기기를 뺀 다른 기기의 로그인이 모두 끊긴다.
     */
    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(
            @Login Long userId,
            @CookieValue(name = "accessToken", required = false) String token,
            @RequestBody PasswordChangeAppRequest request
    ) {
        userService.changePassword(userId, request, token);
        return ResponseEntity.noContent().build();
    }

    /**
     * 회원 탈퇴. 성공하면 로그인 쿠키도 만료시킨다.
     */
    @DeleteMapping("/me")
    public ResponseEntity<Void> withdraw(
            @Login Long userId,
            @RequestBody UserWithdrawAppRequest request
    ) {
        userService.withdraw(userId, request);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, expireCookie().toString())
                .build();
    }

    @PatchMapping
    public ResponseEntity<Void> updateUser(
            @Login Long id,
            @Valid @RequestBody UserUpdateAppRequest request
    ) {
        userService.updateUser(id, request);
        return ResponseEntity.noContent().build();
    }

    private ResponseCookie expireCookie() {
        return AccessTokenCookie.expired(authService.getTokenName(), cookieProperties);
    }

    private ResponseCookie createResponseCookie(String token) {
        return AccessTokenCookie.of(authService.getTokenName(), token, cookieProperties);
    }
}
