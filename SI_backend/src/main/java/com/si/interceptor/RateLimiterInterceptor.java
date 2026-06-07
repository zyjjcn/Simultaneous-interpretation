package com.si.interceptor;

import com.alibaba.fastjson2.JSON;
import com.si.common.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 简易接口限流拦截器（基于滑动窗口计数器）
 * 生产环境建议使用 Redis + Lua 脚本实现分布式限流
 */
@Slf4j
public class RateLimiterInterceptor implements HandlerInterceptor {

    /** 时间窗口 (ms) */
    private static final long WINDOW_MS = 60_000;
    /** 单窗口最大请求数 */
    private static final int MAX_REQUESTS_PER_WINDOW = 100;
    /** 请求记录 */
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String clientIp = getClientIp(request);
        String path = request.getRequestURI();
        String key = clientIp + ":" + path;

        long now = System.currentTimeMillis();
        WindowCounter counter = counters.computeIfAbsent(key, k -> new WindowCounter(now));

        synchronized (counter) {
            // 窗口过期，重置
            if (now - counter.windowStart > WINDOW_MS) {
                counter.windowStart = now;
                counter.count.set(0);
            }

            int currentCount = counter.count.incrementAndGet();
            if (currentCount > MAX_REQUESTS_PER_WINDOW) {
                log.warn("Rate limit exceeded for client={}, path={}, count={}", clientIp, path, currentCount);
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(JSON.toJSONString(
                        ApiResult.tooManyRequests("请求过于频繁，请稍后重试")));
                return false;
            }
        }

        return true;
    }

    /**
     * 获取客户端真实 IP
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 多级代理取第一个 IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    /**
     * 滑动窗口计数器
     */
    private static class WindowCounter {
        long windowStart;
        final AtomicInteger count;

        WindowCounter(long windowStart) {
            this.windowStart = windowStart;
            this.count = new AtomicInteger(0);
        }
    }
}