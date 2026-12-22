package com.trading.clickhouse.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 【職責】一筆歷史成交（tick），是分析倉唯一的事實資料（fact）。
 * <p>【概念】OLAP 的典型寫法：只寫入、不更新；K 線、報表、統計都是「查詢時」從這張事實表聚合出來，
 * 不另外維護會漂移的彙總表。
 * <ul>
 *   <li>{@code tradeId}：上游成交編號＝冪等鍵；同編號重送不得重複計算。</li>
 *   <li>{@code tradeTime}：交易所當地時間（台北），不帶時區；K 線切桶以此為準。</li>
 *   <li>{@code price}：BigDecimal（金額不用 double，避免 0.1+0.2 誤差）。</li>
 * </ul>
 *
 * @param tradeId   上游成交編號（冪等鍵）
 * @param symbol    商品代碼，如 TXF（台指期）、MTX（小台）
 * @param tradeTime 成交時間（交易所當地時間）
 * @param price     成交價
 * @param quantity  成交口數（&gt; 0）
 * @param side      主動買／主動賣
 */
public record TradeTick(
        String tradeId,
        String symbol,
        LocalDateTime tradeTime,
        BigDecimal price,
        long quantity,
        TradeSide side
) {

    /** 交易日＝成交時間的日期（ClickHouse 端為 {@code trade_date MATERIALIZED toDate(trade_time)}）。 */
    public LocalDate tradeDate() {
        return tradeTime.toLocalDate();
    }

    /** 成交金額（點數 × 口數；未乘契約乘數，教學用）。 */
    public BigDecimal turnover() {
        return price.multiply(BigDecimal.valueOf(quantity));
    }
}
