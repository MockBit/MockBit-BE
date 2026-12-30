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