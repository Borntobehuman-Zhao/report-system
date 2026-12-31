package zyx.report.reportcoreservice.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.dto.ResetPasswordDTO;
import zyx.report.reportcoreservice.auth.dto.UserCreateDTO;
import zyx.report.reportcoreservice.auth.dto.UserVO;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.auth.service.UserService;

import java.util.List;

/**
 * 用户管理接口（仅管理员）：列表、新增账号、启用/停用、重置密码。
 * 不开放注册，账号统一由管理员添加并分配角色。
 */
@RestController
@RequestMapping("/system/user")
@RequiredArgsConstructor
@RequireRole(RoleEnum.ADMIN)
public class UserController {

    private final UserService userService;

    @GetMapping("/list")
    public JsonData<List<UserVO>> list() {
        return JsonData.buildSuccess(userService.list());
    }

    @PostMapping
    public JsonData<Long> create(@RequestBody @Valid UserCreateDTO dto) {
        return JsonData.buildSuccess(userService.create(dto));
    }

    /**
     * 启用/停用账号（status: 1启用 0停用）；不能停用当前登录账号
     */
    @PutMapping("/{id}/status")
    public JsonData<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        userService.updateStatus(id, status);
        return JsonData.buildSuccess();
    }

    /**
     * 管理员重置用户密码
     */
    @PutMapping("/{id}/password")
    public JsonData<Void> resetPassword(@PathVariable Long id, @RequestBody @Valid ResetPasswordDTO dto) {
        userService.resetPassword(id, dto.getPassword());
        return JsonData.buildSuccess();
    }
}
