package zyx.report.reportcoreservice.auth.interceptor;

import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.entity.SysUser;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.auth.mapper.SysUserMapper;
import zyx.report.reportcoreservice.auth.support.JwtUtils;
import zyx.report.reportcoreservice.auth.support.LoginUser;
import zyx.report.reportcoreservice.auth.support.UserContext;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;

import java.util.Arrays;

/**
 * 登录与角色拦截器：
 * 1. 从 Authorization: Bearer <token> 解析 JWT，失败抛 UNAUTHORIZED（前端收到 401000 跳登录页）；
 * 2. 校验 @RequireRole（方法优先、类其次），不满足抛 FORBIDDEN；
 * 3. 把当前用户放进 ThreadLocal，请求结束清理。
 * 白名单（/auth/login、/internal/** 等）在 WebMvcConfig 里 exclude。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtUtils jwtUtils;
    private final SysUserMapper userMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 非 Controller 方法（静态资源、错误页等）直接放行
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        // 1. 取 token 并解析
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "未登录或登录已过期");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        Claims claims;
        try {
            claims = jwtUtils.parseToken(token);
        } catch (Exception e) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "登录已过期或令牌无效");
        }
        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException e) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "令牌内容非法");
        }
        // 2. 以数据库为准校验账号仍存在且启用：停用账号后旧 token 立即失效，角色变更也即时生效
        //    （JWT 本身无状态，不查库的话被停用的人还能拿旧 token 用到过期）
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "账号不存在或已停用 userId=" + userId);
        }
        String username = user.getUsername();
        String role = user.getRole();

        // 3. 角色校验：方法上的 @RequireRole 优先，其次类上的
        RequireRole required = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }
        if (required != null && Arrays.stream(required.value()).noneMatch(r -> r.name().equals(role))) {
            throw new BizException(BizCodeEnum.FORBIDDEN, "当前角色无权限访问");
        }

        // 4. 校验通过后才写入上下文，避免异常时 ThreadLocal 残留
        UserContext.set(new LoginUser(userId, username, role));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
