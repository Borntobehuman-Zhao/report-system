package zyx.report.reportcoreservice.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员创建用户入参（不开放注册，账号由管理员添加）。
 */
@Data
public class UserCreateDTO {

    @NotBlank(message = "账号不能为空")
    @Size(max = 64, message = "账号不能超过64字符")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需在6~32位之间")
    private String password;

    @Size(max = 64, message = "姓名不能超过64字符")
    private String nickname;

    @NotBlank(message = "角色不能为空")
    private String role;
}
