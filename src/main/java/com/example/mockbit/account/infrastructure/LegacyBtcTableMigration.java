package com.example.mockbit.account.infrastructure;

import com.example.mockbit.market.domain.Market;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 종목 구분이 생기기 전에는 포지션을 btcs 테이블(사용자당 한 행, 비트코인 전용)에 두었다.
 * 그 테이블이 남아 있으면 아직 옮기지 않은 행을 positions 테이블에 BTC 포지션으로 복사한다.
 *
 * btcs 테이블은 고치거나 지우지 않고 그대로 둔다. 이미 옮긴 사용자는 건너뛰므로 여러 번 실행해도 된다.
 * 옮기지 못하면 사용자의 보유 포지션이 없는 것처럼 보이게 되므로 서버를 띄우지 않는다.
 */
@Slf4j
@Component
public class LegacyBtcTableMigration {

    static final String LEGACY_TABLE = "btcs";

    /** 예전 컬럼 → 새 컬럼. 반드시 있어야 하는 것들 */
    private static final Map<String, String> REQUIRED_COLUMNS = new LinkedHashMap<>();
    /** 예전 테이블이 만들어진 시기에 따라 없을 수 있는 컬럼. 이름은 양쪽이 같다. */
    private static final List<String> OPTIONAL_COLUMNS = List.of(
            "liquidation_price", "take_profit_price", "stop_loss_price", "created_at", "updated_at");

    static {
        REQUIRED_COLUMNS.put("user_id", "user_id");
        REQUIRED_COLUMNS.put("btc_balance", "quantity");
        REQUIRED_COLUMNS.put("avg_entry_price", "avg_entry_price");
        REQUIRED_COLUMNS.put("avg_leverage", "avg_leverage");
        REQUIRED_COLUMNS.put("position", "side");
    }

    private final JdbcTemplate jdbcTemplate;
    private volatile boolean legacyTableExists;

    /**
     * EntityManagerFactory는 쓰지 않지만, positions 테이블이 준비된 뒤에 이 빈이 만들어지도록 받는다.
     */
    public LegacyBtcTableMigration(JdbcTemplate jdbcTemplate, EntityManagerFactory entityManagerFactory) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 웹 요청과 시세 처리가 시작되기 전에 끝나도록 빈 초기화 단계에서 옮긴다.
     */
    @PostConstruct
    void migrateOnStartup() {
        int moved = migrate();
        if (moved > 0) {
            log.info("예전 {} 테이블의 포지션 {}건을 positions 테이블로 옮겼습니다.", LEGACY_TABLE, moved);
        }
    }

    /**
     * @return 이번에 옮긴 행 수
     */
    public int migrate() {
        Set<String> legacyColumns = legacyColumns();
        legacyTableExists = !legacyColumns.isEmpty();
        if (!legacyTableExists) {
            return 0;
        }
        if (!legacyColumns.containsAll(REQUIRED_COLUMNS.keySet())) {
            throw new IllegalStateException(
                    "예전 " + LEGACY_TABLE + " 테이블의 컬럼이 예상과 달라 포지션을 옮길 수 없습니다. - Columns: " + legacyColumns);
        }
        return jdbcTemplate.update(copySql(legacyColumns));
    }

    /**
     * 회원 탈퇴 때 예전 테이블에 남아 있는 행도 지운다. 남겨 두면 사용자 행을 지울 수 없다(외래 키).
     */
    public void deleteByUserId(Long userId) {
        if (legacyTableExists) {
            jdbcTemplate.update("DELETE FROM " + LEGACY_TABLE + " WHERE user_id = ?", userId);
        }
    }

    String copySql(Set<String> legacyColumns) {
        List<String> targets = new ArrayList<>();
        List<String> sources = new ArrayList<>();
        REQUIRED_COLUMNS.forEach((legacy, target) -> {
            sources.add("b." + legacy);
            targets.add(target);
        });
        for (String column : OPTIONAL_COLUMNS) {
            if (legacyColumns.contains(column)) {
                sources.add("b." + column);
                targets.add(column);
            }
        }
        String symbol = Market.DEFAULT.symbol();
        return "INSERT INTO positions (symbol, " + String.join(", ", targets) + ") "
                + "SELECT '" + symbol + "', " + String.join(", ", sources) + " "
                + "FROM " + LEGACY_TABLE + " b "
                + "WHERE NOT EXISTS (SELECT 1 FROM positions p WHERE p.user_id = b.user_id AND p.symbol = '" + symbol + "')";
    }

    /** 예전 테이블의 컬럼 이름(소문자). 테이블이 없으면 비어 있다. */
    private Set<String> legacyColumns() {
        Set<String> columns = jdbcTemplate.execute((ConnectionCallback<Set<String>>) connection -> {
            Set<String> names = new HashSet<>();
            try (ResultSet resultSet = connection.getMetaData()
                    .getColumns(connection.getCatalog(), null, LEGACY_TABLE, null)) {
                while (resultSet.next()) {
                    names.add(resultSet.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                }
            }
            return names;
        });
        return columns == null ? Set.of() : columns;
    }
}
