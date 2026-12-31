package zyx.report.reportcoreservice.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * sys_user 系统用户实体：登录账号、BCrypt 密码哈希、角色、启用状态。
 * 不开放注册，由管理员在用户管理里创建；org_id 为将来多租户预留，目前固定 1。
 */
@Data
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** 登录账号，唯一 */
    private String username;
    /** BCrypt 哈希后的密码，绝不返回给前端 */
    private String password;
    /** 姓名/昵称 */
    private String nickname;
    /** 角色：ADMIN / APPROVER / FILLER */
    private String role;
    /** 所属单位，单主体固定 1 */
    private Long orgId;
    /** 状态：1启用 0停用 */
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
