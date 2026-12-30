package com.example.mockbit.account.domain.repository;

import com.example.mockbit.account.domain.Recharge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
public interface RechargeRepository extends JpaRepository<Recharge, Long> {

    long countByUserIdAndRechargedAtGreaterThanEqual(Long userId, Instant from);
}
