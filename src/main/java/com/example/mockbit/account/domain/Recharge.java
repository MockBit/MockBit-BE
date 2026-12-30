package com.example.mockbit.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 예수금 충전 기록. 하루 충전 횟수를 세는 데 쓴다.
 */
@Entity
@Getter
@Table(name = "recharges", indexes = @Index(name = "idx_recharges_user_recharged_at", columnList = "user_id, recharged_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recharge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, precision = 18, scale = 8)
    private BigDecimal amount;

    @Column(name = "recharged_at", nullable = false)
    private Instant rechargedAt;

    public Recharge(Long userId, BigDecimal amount, Instant rechargedAt) {
        this.userId = userId;
        this.amount = amount;
        this.rechargedAt = rechargedAt;
    }
}
