package zyx.report.reportcoreservice.auth.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户列表展示对象：不包含密码哈希。
 */
@Data
public class UserVO {
    private Long id;
    private String username;
    private String nickname;
    private String role;
    private String roleName;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
