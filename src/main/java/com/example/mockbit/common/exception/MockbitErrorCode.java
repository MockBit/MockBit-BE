package com.example.mockbit.common.exception;

import lombok.Getter;

@Getter
public enum MockbitErrorCode {
    /* Login */
    ID_PASSWORD_INVALID("아이디 또는 비밀번호가 일치하지 않습니다."),
    PASSWORD_MISMATCH("현재 비밀번호가 일치하지 않습니다."),
    SAME_AS_CURRENT_PASSWORD("새 비밀번호가 현재 비밀번호와 같습니다."),
    ONLY_FOR_MEMBER("로그인이 필요한 서비스입니다."),
    TOKEN_NOT_FOUND("토큰이 존재하지 않습니다."),
    TOKEN_NOT_VALID("토큰이 유효하지 않습니다."),
    LOGIN_SESSION_EXPIRED("로그인이 만료되었습니다. 다시 로그인해주세요."),
    ADMIN_ONLY("관리자만 사용할 수 있습니다."),

    /* Signup */
    USER_ID_LENGTH_INVALID("사용자 아이디는 %d자 이상 %d자 이하만 가능합니다."),
    USER_ID_ALREADY_EXIST("이미 존재하는 아이디입니다."),
    USER_PASSWORD_LENGTH_INVALID("사용자 비밀번호는 %d자 이상 %d자 이하만 가능합니다."),
    USER_PASSWORD_FORMAT_INVALID("비밀번호는 적어도 하나의 문자, 숫자, 특수문자가 포함되어야 합니다."),
    USER_NICKNAME_LENGTH_INVALID("사용자 닉네임은 %d자 이상 %d자 이하만 가능합니다."),
    USER_NICKNAME_ALREADY_EXIST("이미 존재하는 닉네임입니다."),
    USER_EMAIL_ADDRESS_FORMAT_INVALID("지원하지 않는 이메일 형식입니다."),
    USER_EMAIL_ADDRESS_EMPTY("이메일을 입력해주세요."),
    USER_EMAIL_CODE_NOT_EQUAL("인증 번호가 일치하지 않습니다."),

    /* Request Validation */
    REQUEST_LIMIT("주문은 5,000윈 이상부터 가능합니다."),
    REQUEST_METHOD_NOT_SUPPORTED("지원하지 않는 요청입니다."),
    REQUEST_NOT_READABLE("읽을 수 없는 요청입니다."),
    REQUEST_OVER("주문 금액이 주문 가능 금액보다 큽니다."),
    REQUEST_EMPTY("요청이 존재하지 않습니다."),

    /* System */
    NO_RESOURCE_REQUEST("존재하지 않는 자원입니다."),
    INTERNAL_SERVER_ERROR("서버에서 예기치 못한 오류가 발생했습니다. 잠시 후에 다시 시도해주세요"),
    REDIS_SERIALIZE_ERROR("레디스 직렬화 오류가 발생했습니다."),
    REDIS_DESERIALIZE_ERROR("레디스 역직렬화 오류가 발생했습니다."),

    /* Order */
    NO_ORDER_RESOURCE("존재하지 않는 주문입니다."),
    INTERNAL_REDIS_ORDER_ERROR("주문 조회를 실패했습니다."),
    ORDER_ERROR("주문 처리 중 오류가 발생했습니다."),
    LIMIT_ORDER_ERROR("지정가 주문 중 오류가 발생했습니다."),
    MARKET_ORDER_ERROR("시장가 주문 중 오류가 발생했습니다."),
    ORDER_NOT_FOUND("지정된 주문을 찾을 수 없습니다."),
    ORDER_DELETE_FAILED("주문을 삭제하는 데 실패했습니다."),
    NOT_ENOUGH_BALANCE("주문 금액이 부족합니다."),
    NOT_ENOUGH_QUANTITY("종료할 수 있는 수량이 부족합니다."),
    USER_NOT_FOUND("존재하지 않는 사용자입니다."),
    ACCOUNT_NOT_FOUND("존재하지 않는 계좌입니다."),
    POSITION_NOT_FOUND("존재하지 않는 포지션입니다."),
    UNSUPPORTED_MARKET("지원하지 않는 종목입니다."),
    NOT_EXISTS_CURRENT_PRICE("현재 가격을 가져오는데 실패했습니다."),
    PRICE_FEED_DELAYED("시세를 받아오지 못하고 있어 지금은 주문할 수 없습니다. 잠시 후 다시 시도해 주세요."),
    INVALID_CANDLE_REQUEST("캔들 조회 조건이 올바르지 않습니다."),
    MARKET_DATA_UNAVAILABLE("시세 데이터를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요."),
    INVALID_STREAM_REQUEST("시세 구독 요청을 읽을 수 없습니다."),
    INVALID_ORDER_TYPE("올바르지 않은 주문 종류입니다."),
    INVALID_ORDER_VALUE("주문 값이 올바르지 않습니다."),
    USER_ID_NOT_EQUALS_ORDER("해당 사용자 외에는 주문을 설정할 수 없습니다."),
    ALREADY_IN_POSITION("교차 포지션 진입은 불가능합니다."),
    QUANTITY_LOCKED_IN_ORDERS("미체결 지정가 종료 주문에 묶인 수량을 빼면 종료 가능 수량이 부족합니다."),
    NO_POSITION("보유 중인 포지션이 없습니다."),
    INVALID_TP_SL("%s"),

    /* Recharge */
    RECHARGE_LIMIT_EXCEEDED("오늘 충전 가능 횟수를 모두 사용했습니다."),

    /* Leaderboard */
    INVALID_LEADERBOARD_CONDITION("올바르지 않은 순위 조회 조건입니다."),

    /* Trade History */
    INVALID_PAGE_REQUEST("올바르지 않은 페이지 요청입니다."),
    INVALID_STATS_CONDITION("올바르지 않은 통계 조회 조건입니다."),

    /* Profile */
    NICKNAME_GENERATION_FAILED("닉네임을 만들지 못했습니다. 다시 시도해주세요."),
    PROFILE_IMAGE_EMPTY("프로필 사진 파일을 선택해주세요."),
    PROFILE_IMAGE_TOO_LARGE("프로필 사진은 %dMB 이하만 올릴 수 있습니다."),
    PROFILE_IMAGE_TYPE_NOT_SUPPORTED("프로필 사진은 JPEG, PNG, GIF 형식만 올릴 수 있습니다."),
    PROFILE_IMAGE_DIMENSION_TOO_LARGE("프로필 사진의 가로·세로 크기가 너무 큽니다."),
    PROFILE_IMAGE_SAVE_FAILED("프로필 사진을 저장하지 못했습니다."),
    DEFAULT_PROFILE_IMAGE_NOT_FOUND("존재하지 않는 기본 프로필 사진입니다."),
    DEFAULT_PROFILE_COLOR_NOT_FOUND("고를 수 없는 배경 색상입니다."),

    /* Community */
    POST_NOT_FOUND("존재하지 않는 글입니다."),
    POST_CONTENT_EMPTY("글 내용을 입력해주세요."),
    POST_CONTENT_TOO_LONG("글은 %d자까지 쓸 수 있습니다."),
    NOT_POST_AUTHOR("글쓴이만 삭제할 수 있습니다."),
    POST_IMAGE_TOO_MANY("사진은 %d장까지 붙일 수 있습니다."),
    POST_IMAGE_EMPTY("비어 있는 사진 파일이 있습니다."),
    POST_IMAGE_TOO_LARGE("사진은 한 장에 %dMB 이하만 올릴 수 있습니다."),
    POST_IMAGE_TYPE_NOT_SUPPORTED("사진은 JPEG, PNG, GIF 형식만 올릴 수 있습니다."),
    POST_IMAGE_DIMENSION_TOO_LARGE("사진의 가로·세로 크기가 너무 큽니다."),
    POST_IMAGE_SAVE_FAILED("사진을 저장하지 못했습니다."),
    CANNOT_FOLLOW_SELF("자기 자신은 팔로우할 수 없습니다."),
    INVALID_FEED_CONDITION("올바르지 않은 목록 조회 조건입니다."),
    COMMENT_NOT_FOUND("존재하지 않는 댓글입니다."),
    COMMENT_CONTENT_EMPTY("댓글 내용을 입력해주세요."),
    COMMENT_CONTENT_TOO_LONG("댓글은 %d자까지 쓸 수 있습니다."),
    NOT_COMMENT_AUTHOR("댓글을 쓴 사람만 삭제할 수 있습니다."),
    COMMUNITY_SUSPENDED("커뮤니티 이용이 정지되었습니다."),

    /* Report */
    REPORT_TARGET_NOT_FOUND("신고할 대상을 찾을 수 없습니다."),
    CANNOT_REPORT_SELF("자기 자신은 신고할 수 없습니다."),
    ALREADY_REPORTED("이미 신고한 대상입니다. 처리 결과를 기다려주세요."),
    INVALID_REPORT("올바르지 않은 신고입니다."),
    REPORT_NOT_FOUND("존재하지 않는 신고입니다."),
    REPORT_ALREADY_HANDLED("이미 처리된 신고입니다."),
    INVALID_REPORT_DECISION("올바르지 않은 처리 내용입니다."),
    CANNOT_SUSPEND_ADMIN("관리자는 정지할 수 없습니다."),
    SUSPENSION_NOT_FOUND("존재하지 않는 정지 기록입니다."),

    /* Suggestion */
    INVALID_SUGGESTION("올바르지 않은 건의입니다."),
    SUGGESTION_CONTENT_EMPTY("건의 내용을 입력해주세요."),
    SUGGESTION_CONTENT_TOO_LONG("건의는 %d자까지 쓸 수 있습니다."),
    SUGGESTION_LIMIT_EXCEEDED("건의는 하루에 %d건까지 보낼 수 있습니다. 내일 다시 보내주세요."),
    SUGGESTION_NOT_FOUND("존재하지 않는 건의입니다.")
    ;

    private final String message;

    MockbitErrorCode(String message) {
        this.message = message;
    }
}
