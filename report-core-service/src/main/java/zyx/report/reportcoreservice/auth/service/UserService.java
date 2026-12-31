package zyx.report.reportcoreservice.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.auth.dto.UserCreateDTO;
import zyx.report.reportcoreservice.auth.dto.UserVO;
import zyx.report.reportcoreservice.auth.entity.SysUser;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.auth.mapper.SysUserMapper;
import zyx.report.reportcoreservice.auth.support.UserContext;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;

import java.util.List;

/**
 * 用户管理服务（仅管理员可操作）：列表、创建、启用/停用、重置密码。
 * 不开放注册；密码统一 BCrypt 哈希后入库，任何接口都不返回密码。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public List<UserVO> list() {
        return userMapper.selectList(new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId))
            .stream()
            .map(this::toVO)
            .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(UserCreateDTO dto) {
        if (!RoleEnum.isValid(dto.getRole())) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "角色不合法 role=" + dto.getRole());
        }
        String username = dto.getUsername().trim();
        Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getUsername, username));
        if (count != null && count > 0) {
            throw new BizException(BizCodeEnum.USERNAME_REPEAT, "username=" + username);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        user.setNickname(dto.getNickname() == null ? "" : dto.getNickname().trim());
        user.setRole(dto.getRole());
        user.setOrgId(1L);
        user.setStatus(1);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 并发创建同名账号时由 uk_username 兜底
            throw new BizException(BizCodeEnum.USERNAME_REPEAT, "username=" + username);
        }
        return user.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "状态只能是 0 或 1");
        }
        SysUser user = requireUser(id);
        if (status == 0 && id.equals(UserContext.require().id())) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "不能停用当前登录账号");
        }
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setStatus(status);
        userMapper.updateById(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, String password) {
        SysUser user = requireUser(id);
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPassword(passwordEncoder.encode(password));
        userMapper.updateById(update);
    }

    private SysUser requireUser(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(BizCodeEnum.USER_NOT_FOUND, "id=" + id);
        }
        return user;
    }

    private UserVO toVO(SysUser user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setRole(user.getRole());
        vo.setRoleName(RoleEnum.descOf(user.getRole()));
        vo.setStatus(user.getStatus());
        vo.setCreateTime(user.getCreateTime());
        vo.setUpdateTime(user.getUpdateTime());
        return vo;
    }
}
