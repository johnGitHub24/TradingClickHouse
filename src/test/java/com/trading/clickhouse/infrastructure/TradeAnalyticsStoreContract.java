package com.trading.clickhouse.infrastructure;

import com.trading.clickhouse.application.DemoSeedService;
import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.CandleInterval;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.domain.SymbolTurnover;
import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】{@link TradeAnalyticsStore} 契約：memory 與 ClickHouse 兩個實作必須對同一份種子算出同一組數字。
 * <p>【技巧】每個測試實例用隨機交易日（2031～2039），真 ClickHouse 上重跑也不會撞到舊資料；
 * 查詢全部以「日」或「時間窗」限定範圍。
 * <p>【概念】種子 12 筆（TXF 8、MTX 4）手算結果見 docs/名詞小辭典.md；這裡是那張表的可執行版本。
 */
public abstract class TradeAnalyticsStoreContract {

    protected TradeAnalyticsStore store;
    protected LocalDate day;

    /** 子類別提供要測的實作。 */
    protected abstract TradeAnalyticsStore newStore();

    @BeforeEach
    void setUpContract() {
        store = newStore();
        day = LocalDate.of(2031, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(0, 3000));
        store.insertNew(DemoSeedService.seedTicks(day));
    }

    protected LocalDateTime at(String hhmmss) {
        return LocalDateTime.of(day, java.time.LocalTime.parse(hhmmss));
    }

    @Test
    @DisplayName("OHLCV-001 1m K 線：TXF 08:45～09:00 → 5 根，O/H/L/C/V 與手算一致")
    void ohlcv_oneMinute() {
        List<Candle> c = store.ohlcv("TXF", CandleInterval.ONE_MINUTE, at("08:45:00"), at("09:00:00"));

        assertThat(c).extracting(Candle::bucketStart)
                .containsExactly(at("08:45:00"), at("08:46:00"), at("08:47:00"), at("08:49:00"), at("08:50:00"));
        assertCandle(c.get(0), "18000", "18010", "17995", "17995", 6, 3);
        assertCandle(c.get(1), "18020", "18030", "18020", "18030", 3, 2);
        assertCandle(c.get(2), "18025", "18025", "18025", "18025", 4, 1);
        assertCandle(c.get(3), "18040", "18040", "18040", "18040", 1, 1);
        assertCandle(c.get(4), "18050", "18050", "18050", "18050", 2, 1);
    }

    @Test
    @DisplayName("OHLCV-002 5m K 線：08:49:59 落在第一根、08:50:00 開新棒")
    void ohlcv_fiveMinutes_boundary() {
        List<Candle> c = store.ohlcv("TXF", CandleInterval.FIVE_MINUTES, at("08:45:00"), at("09:00:00"));

        assertThat(c).hasSize(2);
        assertCandle(c.get(0), "18000", "18040", "17995", "18040", 14, 7);
        assertThat(c.get(0).turnover()).isEqualByComparingTo("252215");
        assertCandle(c.get(1), "18050", "18050", "18050", "18050", 2, 1);
    }

    @Test
    @DisplayName("OHLCV-002 1d K 線＝整日一根；時間窗半開 [from,to) 排除 08:50:00")
    void ohlcv_day_and_halfOpenWindow() {
        List<Candle> d = store.ohlcv("TXF", CandleInterval.ONE_DAY, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
        assertThat(d).hasSize(1);
        assertCandle(d.get(0), "18000", "18050", "17995", "18050", 16, 8);

        List<Candle> cut = store.ohlcv("TXF", CandleInterval.FIVE_MINUTES, at("08:45:00"), at("08:50:00"));
        assertThat(cut).hasSize(1);
        assertThat(cut.get(0).volume()).isEqualTo(14);
    }

    @Test
    @DisplayName("OHLCV-001 不存在的商品／時間窗外 → 空陣列")
    void ohlcv_empty() {
        assertThat(store.ohlcv("ZZZ", CandleInterval.ONE_MINUTE, at("08:45:00"), at("09:00:00"))).isEmpty();
        assertThat(store.ohlcv("TXF", CandleInterval.ONE_MINUTE, at("10:00:00"), at("11:00:00"))).isEmpty();
    }

    @Test
    @DisplayName("REPORT-001 每日報表：TXF／MTX 量、金額、買賣量、中位數口數")
    void dailyStats() {
        List<SymbolDailyStats> rows = store.dailyStats(day);

        assertThat(rows).extracting(SymbolDailyStats::symbol).containsExactly("MTX", "TXF");
        SymbolDailyStats mtx = rows.get(0);
        assertThat(mtx.trades()).isEqualTo(4);
        assertThat(mtx.volume()).isEqualTo(22);
        assertThat(mtx.turnover()).isEqualByComparingTo("396264");
        assertThat(mtx.open()).isEqualByComparingTo("18002");
        assertThat(mtx.close()).isEqualByComparingTo("18020");
        assertThat(mtx.buyVolume()).isEqualTo(15);
        assertThat(mtx.sellVolume()).isEqualTo(7);
        assertThat(mtx.medianQty()).isEqualTo(5);

        SymbolDailyStats txf = rows.get(1);
        assertThat(txf.trades()).isEqualTo(8);
        assertThat(txf.volume()).isEqualTo(16);
        assertThat(txf.turnover()).isEqualByComparingTo("288315");
        assertThat(txf.high()).isEqualByComparingTo("18050");
        assertThat(txf.low()).isEqualByComparingTo("17995");
        assertThat(txf.buyVolume()).isEqualTo(12);
        assertThat(txf.sellVolume()).isEqualTo(4);
        assertThat(txf.medianQty()).isEqualTo(2);

        assertThat(store.dailyStats(day.plusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("STATS-001 Top-N 成交金額：MTX 396264 > TXF 288315；limit=1 只回 MTX")
    void topSymbols() {
        List<SymbolTurnover> top = store.topSymbolsByTurnover(day.atStartOfDay(), day.plusDays(1).atStartOfDay(), 5);
        assertThat(top).extracting(SymbolTurnover::symbol).containsExactly("MTX", "TXF");
        assertThat(top.get(0).turnover()).isEqualByComparingTo("396264");
        assertThat(top.get(1).volume()).isEqualTo(16);

        assertThat(store.topSymbolsByTurnover(day.atStartOfDay(), day.plusDays(1).atStartOfDay(), 1))
                .extracting(SymbolTurnover::symbol).containsExactly("MTX");
    }

    @Test
    @DisplayName("INGEST-002 同 tradeId 重送 → 不重複計算；同批內重複也只算一次")
    void insertNew_isIdempotent() {
        assertThat(store.insertNew(DemoSeedService.seedTicks(day))).isZero();

        TradeTick extra = new TradeTick("EXTRA-" + day, "TXF", at("09:30:00"), new BigDecimal("18100"), 1, TradeSide.BUY);
        assertThat(store.insertNew(List.of(extra, extra))).isEqualTo(1);
        assertThat(store.dailyStats(day).get(1).trades()).isEqualTo(9);
    }

    @Test
    @DisplayName("OHLCV-001 亂序到達：倒著寫入，open／close 仍依成交時間而非到達順序")
    void outOfOrderArrival() {
        LocalDate other = day.plusDays(1);
        List<TradeTick> reversed = new ArrayList<>(DemoSeedService.seedTicks(other));
        Collections.reverse(reversed);
        store.insertNew(reversed);

        List<Candle> c = store.ohlcv("TXF", CandleInterval.FIVE_MINUTES,
                other.atTime(8, 45), other.atTime(9, 0));
        assertCandle(c.get(0), "18000", "18040", "17995", "18040", 14, 7);
    }

    private static void assertCandle(Candle c, String o, String h, String l, String cl, long vol, long trades) {
        assertThat(c.open()).as("open").isEqualByComparingTo(o);
        assertThat(c.high()).as("high").isEqualByComparingTo(h);
        assertThat(c.low()).as("low").isEqualByComparingTo(l);
        assertThat(c.close()).as("close").isEqualByComparingTo(cl);
        assertThat(c.volume()).as("volume").isEqualTo(vol);
        assertThat(c.trades()).as("trades").isEqualTo(trades);
    }
}
