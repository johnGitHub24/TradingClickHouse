package com.trading.clickhouse.common;

import org.springframework.http.HttpStatus;

/**
 * 【職責】可映射 HTTP 狀態的業務例外（如非法 K 線週期、查詢時間窗過大 → 400）。
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** 400 Bad Request 的捷徑。 */
    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    public HttpStatus getStatus() {
        return status;
    }
}
