package com.example.mockbit.user.domain;

import com.example.mockbit.common.domain.BaseEntity;
import jakarta.persistence.*;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "userid", nullable = false, unique = true))
    private Userid userid;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "password", nullable = false))
    private Password password;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "nickname", nullable = false, unique = true))
    private Nickname nickname;

    /** 프로필 사진 파일 이름. 없으면 기본 프로필을 쓴다. */
    @Column(name = "profile_image")
    private String profileImage;

    /** 기본 프로필 그림의 배경 색상 이름. 고르지 않았거나 올린 사진을 쓰면 null이다. */
    @Column(name = "profile_color", length = 20)
    private String profileColor;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, columnDefinition = "varchar(20) not null default 'USER'")
    private UserRole role = UserRole.USER;

    public User(String userid, String password, String nickname) {
        this.userid = new Userid(userid);
        this.password = new Password(password);
        this.nickname = new Nickname(nickname);
    }

    public static User createUser(String userid, String password, String nickname) {
        return new User(userid, password, nickname);
    }

    public void changeNickname(String nickname) {
        this.nickname = new Nickname(nickname);
    }

    /**
     * 프로필 사진을 바꾼다. 골라 둔 배경 색상은 지운다.
     */
    public void changeProfileImage(String fileName) {
        this.profileImage = fileName;
        this.profileColor = null;
    }

    /**
     * 기본 프로필 그림으로 바꾼다.
     *
     * @param color 배경 색상. null이면 그림마다 정해 둔 배경을 쓴다.
     */
    public void changeDefaultProfileImage(DefaultProfileImage image, DefaultProfileColor color) {
        this.profileImage = image.fileName();
        this.profileColor = color == null ? null : color.key();
    }

    public void removeProfileImage() {
        this.profileImage = null;
        this.profileColor = null;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    public void grantAdmin() {
        this.role = UserRole.ADMIN;
    }

    public void changePassword(String rawPassword) {
        this.password = new Password(rawPassword);
    }

    /**
     * 예전 방식으로 저장된 비밀번호를 로그인에 성공한 김에 지금의 방식으로 바꿔 저장한다.
     */
    public void upgradePasswordHashIfLegacy(String rawPassword) {
        if (password.isLegacyHash() && password.matches(rawPassword)) {
            this.password = Password.rehash(rawPassword);
        }
    }

    public boolean isPasswordMismatch(String rawPassword) {
        return !password.matches(rawPassword);
    }
}