package zyx.report.reportcoreservice.auth.dto;

import lombok.Data;

/**
 * 登录/当前用户返回对象：token 只在登录接口返回，/auth/me 返回的 token 为 null。
 */
@Data
public class LoginVO {
    /** JWT，前端存 localStorage，后续请求放 Authorization: Bearer xxx */
    private String token;
    private Long id;
    private String username;
    private String nickname;
    /** 角色编码：ADMIN / APPROVER / FILLER */
    private String role;
    /** 角色中文名，前端展示用 */
    private String roleName;
}
