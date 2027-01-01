package com.example.mockbit.user.domain.repository;

import java.util.List;
import java.time.Instant;
import com.example.mockbit.user.domain.Nickname;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.Userid;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUserid(Userid userid);
    Optional<User> findByNickname(Nickname nickname);

    /** 한 사용자의 쓰기 동작과 탈퇴가 겹치지 않도록 사용자 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /** 이용 통계: 이 시각 이후에 만들어진 것들의 만든 시각 */
    @Query("select e.createdAt from User e where e.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);
}
