package zyx.report.reportcoreservice.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录入参：账号 + 明文密码（HTTPS 传输，服务端用 BCrypt 比对哈希）。
 */
@Data
public class LoginDTO {

    @NotBlank(message = "账号不能为空")
    private String username;

    @NotBlank(message = "密码不能为空")
    private String password;
}
