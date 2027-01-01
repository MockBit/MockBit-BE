package com.example.mockbit.account.presentation;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.PositionService;
import com.example.mockbit.account.application.RechargeService;
import com.example.mockbit.account.application.request.TakeProfitStopLossAppRequest;
import com.example.mockbit.account.application.response.PositionAppResponse;
import com.example.mockbit.account.application.response.RechargeAppResponse;
import com.example.mockbit.account.application.response.RechargeStatusAppResponse;
import com.example.mockbit.common.auth.Login;
import com.example.mockbit.common.properties.CookieProperties;
import com.example.mockbit.market.domain.Market;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/accounts")
@EnableConfigurationProperties(CookieProperties.class)
public class AccountController {

    private final AccountService accountService;
    private final RechargeService rechargeService;
    private final PositionService positionService;

    @GetMapping("/balance")
    public Map<String, Object> balanceInfo(
            @Login Long userId
    ) {
        String balance = accountService.getBalanceByUserId(userId).toPlainString();
        return Map.of("balance", balance);
    }

    /**
     * @param symbol 종목 기호. 없으면 기본 종목(BTC)
     */
    @GetMapping("/position")
    public ResponseEntity<PositionAppResponse> position(
            @Login Long userId,
            @RequestParam(required = false) String symbol
    ) {
        return ResponseEntity.ok(positionService.getPosition(userId, Market.from(symbol)));
    }

    @PutMapping("/position/tp-sl")
    public ResponseEntity<PositionAppResponse> changeTakeProfitAndStopLoss(
            @Login Long userId,
            @RequestBody TakeProfitStopLossAppRequest request
    ) {
        return ResponseEntity.ok(positionService.changeTakeProfitAndStopLoss(
                userId, Market.from(request.symbol()), request.takeProfitPrice(), request.stopLossPrice()));
    }

    @GetMapping("/recharge")
    public ResponseEntity<RechargeStatusAppResponse> rechargeStatus(
            @Login Long userId
    ) {
        return ResponseEntity.ok(rechargeService.getStatus(userId));
    }

    @PostMapping("/recharge")
    public ResponseEntity<RechargeAppResponse> recharge(
            @Login Long userId
    ) {
        return ResponseEntity.ok(rechargeService.recharge(userId));
    }
}
