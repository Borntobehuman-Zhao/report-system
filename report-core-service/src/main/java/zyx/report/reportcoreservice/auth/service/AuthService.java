package zyx.report.reportcoreservice.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.auth.dto.LoginDTO;
import zyx.report.reportcoreservice.auth.dto.LoginVO;
import zyx.report.reportcoreservice.auth.entity.SysUser;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.auth.mapper.SysUserMapper;
import zyx.report.reportcoreservice.auth.support.JwtUtils;
import zyx.report.reportcoreservice.auth.support.LoginUser;
import zyx.report.reportcoreservice.auth.support.UserContext;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;

/**
 * 认证服务：账号密码登录（BCrypt 校验）→ 签发 JWT；/auth/me 返回当前登录用户信息。
 * 不提供注册接口，账号由管理员在用户管理里创建。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;

    public LoginVO login(LoginDTO dto) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUsername, dto.getUsername().trim()));
        // 账号不存在与密码错误返回同一提示，避免暴露账号是否存在
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            throw new BizException(BizCodeEnum.LOGIN_FAILED, "username=" + dto.getUsername());
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(BizCodeEnum.USER_DISABLED, "username=" + user.getUsername());
        }
        String token = jwtUtils.createToken(user);
        return toVO(user, token);
    }

    public LoginVO me() {
        LoginUser current = UserContext.require();
        SysUser user = userMapper.selectById(current.id());
        if (user == null) {
            throw new BizException(BizCodeEnum.UNAUTHORIZED, "用户不存在 id=" + current.id());
        }
        return toVO(user, null);
    }

    private LoginVO toVO(SysUser user, String token) {
        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setRole(user.getRole());
        vo.setRoleName(RoleEnum.descOf(user.getRole()));
        return vo;
    }
}
