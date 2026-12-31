package zyx.report.reportcoreservice.auth.support;

import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;

/**
 * 当前登录用户上下文：AuthInterceptor 解析 token 后 set，afterCompletion 时 clear。
 * 业务代码需要当前用户时调用 UserContext.require()。
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static LoginUser require() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "未登录");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
