package com.zcx.common.web;

/** 当前请求 requestId 的线程边界。 */
public final class RequestIdContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private RequestIdContext() {
    }

    public static void set(String requestId) {
        CURRENT.set(requestId);
    }

    public static String current() {
        String requestId = CURRENT.get();
        return requestId == null ? "req_unknown" : requestId;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
