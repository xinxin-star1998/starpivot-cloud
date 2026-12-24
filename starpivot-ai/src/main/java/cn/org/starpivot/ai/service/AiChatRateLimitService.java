package cn.org.starpivot.ai.service;

import cn.org.starpivot.ai.config.AiProperties;
import cn.org.starpivot.ai.metrics.AiMetrics;
import cn.org.starpivot.common.exception.BizException;
import cn.org.starpivot.common.security.SecurityContextUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AiChatRateLimitService {

    private static final String KEY_PREFIX = "ai:chat:rate:";

    /** 计数与过期时间必须原子写入，避免进程中断导致 key 永不过期、用户被永久限流 */
    private static final DefaultRedisScript<Long> INCR_WITH_TTL_SCRIPT = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1]) "
                    + "if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end "
                    + "return count",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final AiProperties aiProperties;
    private final AiMetrics aiMetrics;

    public void checkChatRequest() {
        AiProperties.RateLimitProperties config = aiProperties.getRateLimit();
        if (config == null || !config.isEnabled()) {
            return;
        }
        Long userId = SecurityContextUtils.getUserId();
        if (userId == null) {
            throw new BizException("请先登录后再使用 AI 对话");
        }
        int maxPerMinute = Math.max(1, config.getMaxRequestsPerMinute());
        String key = KEY_PREFIX + userId;
        Long count = redisTemplate.execute(
                INCR_WITH_TTL_SCRIPT, List.of(key), String.valueOf(Duration.ofMinutes(1).toMillis()));
        if (count != null && count > maxPerMinute) {
            aiMetrics.recordRateLimitRejected();
            throw new BizException("对话请求过于频繁，请稍后再试");
        }
    }
}
