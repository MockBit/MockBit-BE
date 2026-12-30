package com.example.mockbit.account.domain.repository;

import com.example.mockbit.account.domain.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByUserId(Long userId);

    /** 같은 계좌에 대한 동시 요청을 줄 세우기 위해 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.user.id = :userId")
    Optional<Account> findByUserIdForUpdate(@Param("userId") Long userId);

    @Query("SELECT a.user.id AS userId, a.balance AS balance FROM Account a WHERE a.user.id IN :userIds")
    List<UserBalance> findBalancesByUserIds(@Param("userIds") Collection<Long> userIds);

    interface UserBalance {
        Long getUserId();

        BigDecimal getBalance();
    }
}
