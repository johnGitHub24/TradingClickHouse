package com.trading.clickhouse.domain;

/**
 * 【職責】成交方向（主動買／主動賣）。
 * <p>【概念】對應 ClickHouse {@code Enum8('BUY' = 1, 'SELL' = 2)}：只佔 1 byte，比存字串省空間也好壓縮。
 * 每日報表用它拆買量／賣量（{@code sumIf(quantity, side = 'BUY')}）。
 */
public enum TradeSide {
    BUY,
    SELL
}
