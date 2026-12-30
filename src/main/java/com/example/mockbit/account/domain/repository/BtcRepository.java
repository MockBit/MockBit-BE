package com.example.mockbit.account.domain.repository;

import com.example.mockbit.account.domain.Btc;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface BtcRepository extends JpaRepository<Btc, Long> {
    Optional<Btc> findByUserId(Long userId);

    @Query("SELECT b.user.id FROM Btc b WHERE b.btcBalance > 0")
    List<Long> findAllUserIdsWithBtcBalance();

    @Query("SELECT b.user.id AS userId, b AS btc FROM Btc b WHERE b.user.id IN :userIds")
    List<UserBtc> findAllByUserIds(@Param("userIds") Collection<Long> userIds);

    interface UserBtc {
        Long getUserId();

        Btc getBtc();
    }
}
