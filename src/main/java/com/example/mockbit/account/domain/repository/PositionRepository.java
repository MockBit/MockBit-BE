package com.example.mockbit.account.domain.repository;

import com.example.mockbit.account.domain.Position;
import com.example.mockbit.market.domain.Market;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PositionRepository extends JpaRepository<Position, Long> {

    Optional<Position> findByUserIdAndMarket(Long userId, Market market);

    /** 한 종목에 열린 포지션이 있는 사용자. 시세가 들어올 때마다 이 사용자들의 손익과 청산 여부를 본다. */
    @Query("SELECT p.user.id FROM Position p WHERE p.market = :market AND p.quantity > 0")
    List<Long> findUserIdsWithOpenPosition(@Param("market") Market market);

    /** 사용자들의 포지션을 종목 구분 없이 모두 읽는다. */
    @Query("SELECT p.user.id AS userId, p AS position FROM Position p WHERE p.user.id IN :userIds")
    List<UserPosition> findAllByUserIds(@Param("userIds") Collection<Long> userIds);

    @Modifying
    @Query("DELETE FROM Position p WHERE p.user.id = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    interface UserPosition {
        Long getUserId();
        Position getPosition();
    }
}
