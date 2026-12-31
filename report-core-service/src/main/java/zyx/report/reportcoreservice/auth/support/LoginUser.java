package zyx.report.reportcoreservice.auth.support;

/**
 * 当前登录用户（从 JWT 解析后放进 ThreadLocal，请求结束清理）。
 */
public record LoginUser(Long id, String username, String role) {
}
