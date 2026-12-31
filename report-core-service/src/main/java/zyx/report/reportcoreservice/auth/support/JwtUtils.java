package zyx.report.reportcoreservice.auth.support;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.auth.config.JwtProperties;
import zyx.report.reportcoreservice.auth.entity.SysUser;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 工具：HS256 签发与校验，subject 存用户 id，claim 存 username/role。
 * 无状态登录：服务端不存 session，token 过期后重新登录。
 */
@Component
@RequiredArgsConstructor
public class JwtUtils {

    private final JwtProperties properties;

    private SecretKey signKey() {
        return Keys.hmacShaKeyFor(properties.getSecret().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 签发 token
     */
    public String createToken(SysUser user) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + properties.getExpireHours() * 3600_000L);
        return Jwts.builder()
            .subject(String.valueOf(user.getId()))
            .claim("username", user.getUsername())
            .claim("role", user.getRole())
            .issuedAt(now)
            .expiration(expiration)
            .signWith(signKey())
            .compact();
    }

    /**
     * 解析并校验 token（签名、过期）；非法/过期抛 JwtException，由拦截器转成未登录错误
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
            .verifyWith(signKey())
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
