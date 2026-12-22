package com.trading.clickhouse.domain;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Optional;

/**
 * 【職責】K 線週期白名單（1m／5m／15m／1h／1d）與切桶規則。
 * <p>【技巧】切桶＝把時間「向下取整」到週期起點：{@code floor(秒數 / 週期秒數) × 週期秒數}。
 * 以 UTC 偏移 0 換算秒數，等於直接在「當地時間」上取整，與 ClickHouse
 * {@code toStartOfInterval(trade_time, INTERVAL 5 MINUTE)}（伺服器時區＝Asia/Taipei）結果一致。
 * <p>【概念】ClickHouse 的 {@code INTERVAL n UNIT} 不能用 JDBC 參數綁定，所以 SQL 片段
 * {@link #clickHouseInterval()} 只從本 enum 取（白名單），使用者字串永遠不會拼進 SQL。
 */
public enum CandleInterval {

    ONE_MINUTE("1m", 60, "INTERVAL 1 MINUTE"),
    FIVE_MINUTES("5m", 300, "INTERVAL 5 MINUTE"),
    FIFTEEN_MINUTES("15m", 900, "INTERVAL 15 MINUTE"),
    ONE_HOUR("1h", 3600, "INTERVAL 1 HOUR"),
    ONE_DAY("1d", 86400, "INTERVAL 1 DAY");

    private final String code;
    private final long seconds;
    private final String clickHouseInterval;

    CandleInterval(String code, long seconds, String clickHouseInterval) {
        this.code = code;
        this.seconds = seconds;
        this.clickHouseInterval = clickHouseInterval;
    }

    /** API 代碼，如 {@code 5m}。 */
    public String code() {
        return code;
    }

    /** 週期秒數。 */
    public long seconds() {
        return seconds;
    }

    /** ClickHouse SQL 的 INTERVAL 片段（白名單常數，非使用者輸入）。 */
    public String clickHouseInterval() {
        return clickHouseInterval;
    }

    /**
     * 【職責】API 字串 → 週期；不在白名單回 empty（由 Service 轉 400）。
     */
    public static Optional<CandleInterval> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String c = code.trim();
        return Arrays.stream(values()).filter(i -> i.code.equals(c)).findFirst();
    }

    /**
     * 【職責】回傳 {@code time} 所屬 K 棒的起點。
     * <p>例：5m 週期，08:47:15 → 08:45:00；08:50:00 → 08:50:00（剛好落在邊界屬於新棒）。
     */
    public LocalDateTime bucketStart(LocalDateTime time) {
        long epoch = time.toEpochSecond(ZoneOffset.UTC);
        long start = Math.floorDiv(epoch, seconds) * seconds;
        return LocalDateTime.ofEpochSecond(start, 0, ZoneOffset.UTC);
    }
}
