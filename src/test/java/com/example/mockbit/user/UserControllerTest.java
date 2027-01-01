package com.example.mockbit.user;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.user.application.ProfileImageService;
import com.example.mockbit.user.application.UserService;
import com.example.mockbit.user.application.request.PasswordChangeAppRequest;
import com.example.mockbit.user.application.request.UserJoinAppRequest;
import com.example.mockbit.user.application.request.UserLoginAppRequest;
import com.example.mockbit.user.application.request.UserWithdrawAppRequest;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.presentation.UserController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class UserControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private UserService userService;

    @MockBean
    private ProfileImageService profileImageService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    @Test
    void 내_정보를_조회한다() throws Exception {
        when(userService.getMyInfo(USER_ID)).thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", null, "USER"));

        mockMvc.perform(get("/api/users/me").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.userid").value("tester01"))
                .andExpect(jsonPath("$.nickname").value("테스터"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void 로그인하지_않으면_내_정보를_쓸_수_없다() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Current1!\",\"newPassword\":\"Changed2@\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Current1!\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    @Test
    void 비밀번호를_바꾼다() throws Exception {
        Cookie cookie = loginCookie();

        mockMvc.perform(put("/api/users/me/password").cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Current1!\",\"newPassword\":\"Changed2@\"}"))
                .andExpect(status().isNoContent());

        // 지금 쓰는 로그인은 남겨야 하므로 요청에 쓰인 토큰을 그대로 넘긴다.
        verify(userService).changePassword(USER_ID, new PasswordChangeAppRequest("Current1!", "Changed2@"), cookie.getValue());
    }

    @Test
    void 현재_비밀번호가_틀리면_이유를_알려_준다() throws Exception {
        doThrow(new MockBitException(MockbitErrorCode.PASSWORD_MISMATCH))
                .when(userService).changePassword(eq(USER_ID), eq(new PasswordChangeAppRequest("Wrong999!", "Changed2@")), anyString());

        mockMvc.perform(put("/api/users/me/password").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Wrong999!\",\"newPassword\":\"Changed2@\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PASSWORD_MISMATCH"))
                .andExpect(jsonPath("$.message").value("현재 비밀번호가 일치하지 않습니다."));
    }

    @Test
    void 탈퇴하면_로그인_쿠키도_만료시킨다() throws Exception {
        mockMvc.perform(delete("/api/users/me").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Current1!\"}"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        allOf(containsString("accessToken="), containsString("Max-Age=0"))));

        verify(userService).withdraw(USER_ID, new UserWithdrawAppRequest("Current1!"));
    }

    @Test
    void 비밀번호가_틀려_탈퇴하지_못하면_로그인은_그대로다() throws Exception {
        doThrow(new MockBitException(MockbitErrorCode.PASSWORD_MISMATCH))
                .when(userService).withdraw(USER_ID, new UserWithdrawAppRequest("Wrong999!"));

        mockMvc.perform(delete("/api/users/me").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Wrong999!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PASSWORD_MISMATCH"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void 로그인_없이_자동_닉네임을_받는다() throws Exception {
        when(userService.generateNickname()).thenReturn("순조로운곰123");

        mockMvc.perform(get("/api/users/random-nickname"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("순조로운곰123"));
    }

    @Test
    void 닉네임을_바꾼다() throws Exception {
        when(userService.changeNickname(USER_ID, "새닉네임"))
                .thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "새닉네임", null, "USER"));

        mockMvc.perform(put("/api/users/me/nickname").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"새닉네임\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("새닉네임"));
    }

    @Test
    void 이미_쓰이는_닉네임이면_이유를_알려_준다() throws Exception {
        when(userService.changeNickname(USER_ID, "이미있음"))
                .thenThrow(new MockBitException(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST));

        mockMvc.perform(put("/api/users/me/nickname").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"이미있음\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("USER_NICKNAME_ALREADY_EXIST"));
    }

    @Test
    void 프로필_사진을_올린다() throws Exception {
        byte[] content = {1, 2, 3};
        when(profileImageService.upload(USER_ID, 3L, content))
                .thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", "/api/profile-images/a.jpg", "USER"));

        mockMvc.perform(multipart(HttpMethod.PUT, "/api/users/me/profile-image")
                        .file(new MockMultipartFile("file", "me.jpg", "image/jpeg", content))
                        .cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value("/api/profile-images/a.jpg"));
    }

    @Test
    void 파일_없이_프로필_사진을_올리면_거부한다() throws Exception {
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/users/me/profile-image").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PROFILE_IMAGE_EMPTY"));
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/users/me/profile-image")
                        .file(new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]))
                        .cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PROFILE_IMAGE_EMPTY"));

        verifyNoInteractions(profileImageService);
    }

    @Test
    void 프로필_사진을_지우면_기본_프로필로_돌아간다() throws Exception {
        when(profileImageService.remove(USER_ID)).thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", null, "USER"));

        mockMvc.perform(delete("/api/users/me/profile-image").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").isEmpty());
    }

    @Test
    void 로그인하지_않으면_닉네임과_프로필_사진을_바꿀_수_없다() throws Exception {
        mockMvc.perform(put("/api/users/me/nickname")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"새닉네임\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/users/me/profile-image")
                        .file(new MockMultipartFile("file", "me.jpg", "image/jpeg", new byte[]{1})))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/users/me/profile-image"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(profileImageService);
    }

    @Test
    void 관리자의_내_정보에는_관리자라고_적힌다() throws Exception {
        when(userService.getMyInfo(USER_ID)).thenReturn(
                new MyInfoAppResponse(USER_ID, "admin0001", "관리자", "/api/profile-images/default-ox.svg", "ADMIN"));

        mockMvc.perform(get("/api/users/me").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.profileImageUrl").value("/api/profile-images/default-ox.svg"));
    }

    @Test
    void 로그인하면_토큰을_쿠키로_내려_준다() throws Exception {
        when(userService.login(new UserLoginAppRequest("tester01", "Current1!"))).thenReturn("issued-token");

        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userid\":\"tester01\",\"password\":\"Current1!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("accessToken=issued-token")));
    }

    @Test
    void 로그아웃하면_그_토큰은_서버에서도_더_쓸_수_없고_쿠키를_지운다() throws Exception {
        Cookie cookie = loginCookie();
        when(userService.getMyInfo(USER_ID)).thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", null, "USER"));
        mockMvc.perform(get("/api/users/me").cookie(cookie)).andExpect(status().isOk());

        mockMvc.perform(post("/api/users/logout").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        allOf(containsString("accessToken="), containsString("Max-Age=0"))));

        mockMvc.perform(get("/api/users/me").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"))
                .andExpect(jsonPath("$.message").value("로그인이 만료되었습니다. 다시 로그인해주세요."));
    }

    @Test
    void 한_기기에서_로그아웃해도_다른_기기의_로그인은_그대로다() throws Exception {
        Cookie phone = loginCookie();
        Cookie laptop = loginCookie();
        when(userService.getMyInfo(USER_ID)).thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", null, "USER"));

        mockMvc.perform(post("/api/users/logout").cookie(phone)).andExpect(status().isOk());

        mockMvc.perform(get("/api/users/me").cookie(phone)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/me").cookie(laptop)).andExpect(status().isOk());
    }

    @Test
    void 쿠키가_없거나_토큰이_틀려도_로그아웃은_성공으로_답하고_쿠키를_지운다() throws Exception {
        mockMvc.perform(post("/api/users/logout"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        mockMvc.perform(post("/api/users/logout").cookie(new Cookie(authService.getTokenName(), "broken")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void 로그인_없이_기본_프로필_그림_목록을_열두_띠_순서로_받는다() throws Exception {
        mockMvc.perform(get("/api/users/default-profile-images"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(12)))
                .andExpect(jsonPath("$.images[0].key").value("rat"))
                .andExpect(jsonPath("$.images[0].name").value("쥐"))
                .andExpect(jsonPath("$.images[0].imageUrl").value("/api/profile-images/default-rat.svg"))
                .andExpect(jsonPath("$.images[4].key").value("dragon"))
                .andExpect(jsonPath("$.images[11].key").value("pig"))
                .andExpect(jsonPath("$.images[11].name").value("돼지"))
                .andExpect(jsonPath("$.colors", hasSize(10)))
                .andExpect(jsonPath("$.colors[0].key").value("sky"))
                .andExpect(jsonPath("$.colors[0].name").value("하늘"))
                .andExpect(jsonPath("$.colors[0].hex").value("#CFE6FF"))
                .andExpect(jsonPath("$.colors[9].key").value("charcoal"));

        verifyNoInteractions(userService, profileImageService);
    }

    @Test
    void 기본_프로필_그림_가운데_하나로_바꾼다() throws Exception {
        when(profileImageService.chooseDefault(USER_ID, "rat", null)).thenReturn(
                new MyInfoAppResponse(USER_ID, "tester01", "테스터", "/api/profile-images/default-rat.svg", "USER"));

        mockMvc.perform(put("/api/users/me/profile-image/default").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"rat\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value("/api/profile-images/default-rat.svg"));
    }

    @Test
    void 기본_프로필_그림과_배경_색상을_함께_고르면_주소에_색상이_붙어_온다() throws Exception {
        when(profileImageService.chooseDefault(USER_ID, "rat", "sky")).thenReturn(
                new MyInfoAppResponse(USER_ID, "tester01", "테스터", "/api/profile-images/default-rat.svg?color=sky", "USER"));

        mockMvc.perform(put("/api/users/me/profile-image/default").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"rat\",\"color\":\"sky\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value("/api/profile-images/default-rat.svg?color=sky"));
    }

    @Test
    void 없는_배경_색상을_고르면_이유를_알려_준다() throws Exception {
        when(profileImageService.chooseDefault(USER_ID, "rat", "rainbow"))
                .thenThrow(new MockBitException(MockbitErrorCode.DEFAULT_PROFILE_COLOR_NOT_FOUND));

        mockMvc.perform(put("/api/users/me/profile-image/default").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"rat\",\"color\":\"rainbow\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DEFAULT_PROFILE_COLOR_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("고를 수 없는 배경 색상입니다."));
    }

    @Test
    void 가입할_때_고른_그림과_배경_색상을_그대로_넘긴다() throws Exception {
        when(userService.join(new UserJoinAppRequest("newbie001", "abcd1234a1!", "직접정함", "rat", "sky"))).thenReturn(7L);
        when(userService.join(new UserJoinAppRequest("newbie002", "abcd1234a1!", "직접정함2", "rat", null))).thenReturn(8L);

        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userid\":\"newbie001\",\"password\":\"abcd1234a1!\",\"nickname\":\"직접정함\",\"profileImage\":\"rat\",\"profileColor\":\"sky\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("7"));
        // 색상을 모르는 예전 화면이 보내는 본문도 그대로 받는다.
        mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userid\":\"newbie002\",\"password\":\"abcd1234a1!\",\"nickname\":\"직접정함2\",\"profileImage\":\"rat\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("8"));
    }

    @Test
    void 없는_기본_프로필_그림을_고르면_이유를_알려_주고_로그인하지_않으면_고를_수_없다() throws Exception {
        when(profileImageService.chooseDefault(USER_ID, "unicorn", null))
                .thenThrow(new MockBitException(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND));

        mockMvc.perform(put("/api/users/me/profile-image/default").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"unicorn\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("DEFAULT_PROFILE_IMAGE_NOT_FOUND"));
        mockMvc.perform(put("/api/users/me/profile-image/default")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"rat\"}"))
                .andExpect(status().isUnauthorized());

        verify(profileImageService, never()).chooseDefault(any(), eq("rat"), any());
    }

    @Test
    void 탈퇴한_사용자의_토큰으로_내_정보를_읽으면_로그인이_필요하다고_답한다() throws Exception {
        when(userService.getMyInfo(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        mockMvc.perform(get("/api/users/me").cookie(loginCookie()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ONLY_FOR_MEMBER"));
    }
}
