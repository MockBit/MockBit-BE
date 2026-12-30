package com.example.mockbit.account.presentation;

import com.example.mockbit.account.domain.MarginPolicy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 화면이 예상 청산가와 경고 기준을 서버와 같은 값으로 계산하도록 거래 규칙을 알려 준다.
 */
@RestController
@RequestMapping("/api/trading")
public class TradingConfigController {

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of(
                "maintenanceMarginRate", MarginPolicy.MAINTENANCE_MARGIN_RATE.toPlainString(),
                "maxLeverage", MarginPolicy.MAX_LEVERAGE,
                "minOrderPrice", MarginPolicy.MIN_ORDER_PRICE.toPlainString(),
                "liquidationWarningRatio", MarginPolicy.LIQUIDATION_WARNING_RATIO.toPlainString()
        );
    }
}
