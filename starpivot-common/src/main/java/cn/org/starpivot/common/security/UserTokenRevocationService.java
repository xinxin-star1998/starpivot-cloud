package cn.org.starpivot.common.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 用户级登录态吊销服务。
 * <p>单 Token 黑名单只能拉黑已知 Token，无法覆盖多设备场景。本服务通过用户级吊销时间戳
 * （{@link SecurityConstants#USER_REVOKED_BEFORE_PREFIX}）使该时间点及之前签发的所有
 * Access Token 被网关拒绝，同时删除该用户全部刷新会话，阻断续期通道。</p>
 * <p>供用户停用、删除等需要立即失效全部登录态的场景调用。</p>
 */
@Slf4j
@RequiredArgsConstructor
public class UserTokenRevocationService {

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 吊销用户全部登录态：写入用户级吊销时间戳，并删除全部刷新会话。
     * <p>时间戳写入失败必须抛出异常，调用方不能把吊销视为成功。</p>
     *
     * @param userId 用户 ID
     */
    public void revokeAll(Long userId) {
        if (userId == null) {
            return;
        }
        markRevokedBefore(userId);
        deleteRefreshSessions(userId);
    }

    private void markRevokedBefore(Long userId) {
        String key = SecurityConstants.USER_REVOKED_BEFORE_PREFIX + userId;
        try {
            long revokedBeforeMillis = System.currentTimeMillis();
            // TTL 覆盖刷新会话最长寿命，确保存量 Token 全部过期前标记一直有效
            stringRedisTemplate.opsForValue().set(
                    key,
                    String.valueOf(revokedBeforeMillis),
                    SecurityConstants.DEFAULT_REFRESH_TOKEN_TTL,
                    TimeUnit.MILLISECONDS);
            log.info("已设置用户 {} 的 Token 吊销时间戳: {}", userId, revokedBeforeMillis);
        } catch (Exception e) {
            log.error("设置用户 Token 吊销时间戳失败, userId={}", userId, e);
            throw new IllegalStateException("设置用户 Token 吊销时间戳失败", e);
        }
    }

    private void deleteRefreshSessions(Long userId) {
        try {
            Set<String> keys = new HashSet<>();
            // 兼容旧格式 login_tokens:refresh:{userId}（单会话）
            keys.add(SecurityConstants.REFRESH_TOKEN_PREFIX + userId);
            String pattern = SecurityConstants.REFRESH_TOKEN_PREFIX + userId + ":*";
            try (Cursor<String> cursor = stringRedisTemplate.scan(
                    ScanOptions.scanOptions().match(pattern).count(100).build())) {
                cursor.forEachRemaining(keys::add);
            }
            stringRedisTemplate.delete(keys);
            log.info("已删除用户 {} 的全部刷新会话, 数量={}", userId, keys.size());
        } catch (Exception e) {
            // 吊销时间戳已能阻断存量 Access Token，会话删除失败仅记录日志
            log.error("删除用户刷新会话失败, userId={}", userId, e);
        }
    }
}
