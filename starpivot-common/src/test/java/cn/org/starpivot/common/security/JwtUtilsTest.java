package cn.org.starpivot.common.security;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * JWT 毫秒级签发时间相关测试：新 Token 携带 iatMs，旧 Token 回退秒级 iat。
 */
class JwtUtilsTest {

    @Test
    void getIssuedAtMillisPrefersIatMsClaim() {
        Claims claims = mock(Claims.class);
        when(claims.get(SecurityConstants.CLAIM_ISSUED_AT_MS)).thenReturn(1_700_000_000_123L);

        assertEquals(1_700_000_000_123L, JwtUtils.getIssuedAtMillis(claims));
    }

    @Test
    void getIssuedAtMillisFallsBackToLegacyIat() {
        Claims claims = mock(Claims.class);
        when(claims.get(SecurityConstants.CLAIM_ISSUED_AT_MS)).thenReturn(null);
        when(claims.getIssuedAt()).thenReturn(new Date(1_700_000_000_000L));

        assertEquals(1_700_000_000_000L, JwtUtils.getIssuedAtMillis(claims));
    }

    @Test
    void getIssuedAtMillisReturnsNullWhenMissing() {
        assertNull(JwtUtils.getIssuedAtMillis(null));

        Claims claims = mock(Claims.class);
        when(claims.get(SecurityConstants.CLAIM_ISSUED_AT_MS)).thenReturn(null);
        when(claims.getIssuedAt()).thenReturn(null);
        assertNull(JwtUtils.getIssuedAtMillis(claims));
    }

    @Test
    void createTokenCarriesIssuedAtMillisClaim() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("test-secret-key-for-jwt-signing-32chars");
        properties.setExpire(3_600_000L);
        LoginUser user = LoginUser.builder()
                .userId(7L)
                .username("tester")
                .roles(List.of("admin"))
                .build();

        String token = JwtUtils.createToken(user, properties);
        Claims claims = JwtUtils.parseToken(token, properties.getSecret());

        Long issuedAtMillis = JwtUtils.getIssuedAtMillis(claims);
        assertNotNull(issuedAtMillis);
        assertEquals(claims.getIssuedAt().getTime() / 1000, issuedAtMillis / 1000);
        assertEquals(7L, JwtUtils.toLoginUser(claims).getUserId());
    }
}
