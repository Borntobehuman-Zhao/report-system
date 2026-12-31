package zyx.report.reportcoreservice.auth.annotation;

import zyx.report.reportcoreservice.auth.enums.RoleEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 角色要求注解：标在 Controller 类或方法上。
 * 方法上的注解优先于类上的；没标注解的接口默认只要求登录（任意角色）。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {

    /** 允许访问的角色，满足任意一个即可 */
    RoleEnum[] value();
}
