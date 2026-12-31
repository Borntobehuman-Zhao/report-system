package zyx.report.reportcoreservice.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.dto.LoginDTO;
import zyx.report.reportcoreservice.auth.dto.LoginVO;
import zyx.report.reportcoreservice.auth.service.AuthService;

/**
 * 认证接口：登录（白名单，不需要 token）与当前用户信息。
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public JsonData<LoginVO> login(@RequestBody @Valid LoginDTO dto) {
        return JsonData.buildSuccess(authService.login(dto));
    }

    /**
     * 当前登录用户：前端刷新页面后用 token 换回用户信息/角色
     */
    @GetMapping("/me")
    public JsonData<LoginVO> me() {
        return JsonData.buildSuccess(authService.me());
    }
}
