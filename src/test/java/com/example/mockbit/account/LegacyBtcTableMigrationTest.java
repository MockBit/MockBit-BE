package com.example.mockbit.account;

import com.example.mockbit.account.infrastructure.LegacyBtcTableMigration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyBtcTableMigrationTest {

    private static final Set<String> FULL_COLUMNS = Set.of(
            "id", "user_id", "btc_balance", "avg_entry_price", "avg_leverage", "position",
            "liquidation_price", "take_profit_price", "stop_loss_price", "created_at", "updated_at");

    @Mock
    private JdbcTemplate jdbcTemplate;

    private LegacyBtcTableMigration migration;

    @BeforeEach
    void setUp() {
        migration = new LegacyBtcTableMigration(jdbcTemplate, null);
    }

    @SuppressWarnings("unchecked")
    private void legacyTableHas(Set<String> columns) {
        when(jdbcTemplate.execute(any(ConnectionCallback.class))).thenReturn(columns);
    }

    private String executedSql() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(sql.capture());
        return sql.getValue();
    }

    @Test
    void 예전_테이블의_포지션을_BTC_포지션으로_복사한다() {
        legacyTableHas(FULL_COLUMNS);
        when(jdbcTemplate.update(anyString())).thenReturn(3);

        assertThat(migration.migrate()).isEqualTo(3);

        assertThat(executedSql()).isEqualTo(
                "INSERT INTO positions (symbol, user_id, quantity, avg_entry_price, avg_leverage, side, "
                        + "liquidation_price, take_profit_price, stop_loss_price, created_at, updated_at) "
                        + "SELECT 'BTC', b.user_id, b.btc_balance, b.avg_entry_price, b.avg_leverage, b.position, "
                        + "b.liquidation_price, b.take_profit_price, b.stop_loss_price, b.created_at, b.updated_at "
                        + "FROM btcs b "
                        + "WHERE NOT EXISTS (SELECT 1 FROM positions p WHERE p.user_id = b.user_id AND p.symbol = 'BTC')");
    }

    @Test
    void 이미_옮긴_사용자는_다시_넣지_않는다() {
        legacyTableHas(FULL_COLUMNS);

        migration.migrate();

        assertThat(executedSql()).contains("WHERE NOT EXISTS (SELECT 1 FROM positions p WHERE p.user_id = b.user_id");
    }

    @Test
    void 익절_손절_컬럼이_생기기_전의_테이블도_옮긴다() {
        legacyTableHas(Set.of("id", "user_id", "btc_balance", "avg_entry_price", "avg_leverage", "position", "liquidation_price"));

        migration.migrate();

        assertThat(executedSql())
                .contains("side, liquidation_price) SELECT")
                .doesNotContain("take_profit_price")
                .doesNotContain("created_at");
    }

    @Test
    void 예전_테이블이_없으면_아무것도_하지_않는다() {
        legacyTableHas(Set.of());

        assertThat(migration.migrate()).isZero();
        migration.deleteByUserId(1L);

        verify(jdbcTemplate, never()).update(anyString());
        verify(jdbcTemplate, never()).update(anyString(), anyLong());
    }

    @Test
    void 필요한_컬럼이_없으면_옮기지_않고_실패한다() {
        legacyTableHas(Set.of("id", "user_id", "avg_entry_price"));

        assertThatThrownBy(() -> migration.migrate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("btcs");
        verify(jdbcTemplate, never()).update(anyString());
    }

    @Test
    void 예전_테이블이_있으면_탈퇴하는_사용자의_행도_지운다() {
        legacyTableHas(FULL_COLUMNS);
        migration.migrate();

        migration.deleteByUserId(7L);

        verify(jdbcTemplate).update("DELETE FROM btcs WHERE user_id = ?", 7L);
    }
}
