package cn.org.starpivot.common.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用户级登录态吊销服务测试：覆盖时间戳写入、刷新会话清理与失败语义。
 */
@ExtendWith(MockitoExtension.class)
class UserTokenRevocationServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private Cursor<String> cursor;

    private UserTokenRevocationService service;

    @BeforeEach
    void setUp() {
        service = new UserTokenRevocationService(redisTemplate);
    }

    @Test
    void revokeAllWritesTimestampAndDeletesSessions() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);

        service.revokeAll(7L);

        verify(valueOperations).set(
                eq(SecurityConstants.USER_REVOKED_BEFORE_PREFIX + 7),
                anyString(),
                eq(SecurityConstants.DEFAULT_REFRESH_TOKEN_TTL),
                eq(java.util.concurrent.TimeUnit.MILLISECONDS));
        verify(redisTemplate).delete(anyCollection());
    }

    @Test
    void revokeAllWithNullUserIdDoesNothing() {
        service.revokeAll(null);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void revokeAllThrowsWhenTimestampWriteFails() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new RuntimeException("redis down")).when(valueOperations)
                .set(anyString(), anyString(), anyLong(), any());

        assertThrows(IllegalStateException.class, () -> service.revokeAll(7L));
    }

    @Test
    void revokeAllIgnoresSessionDeleteFailure() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.scan(any(ScanOptions.class))).thenThrow(new RuntimeException("scan error"));

        assertDoesNotThrow(() -> service.revokeAll(7L));
    }
}
