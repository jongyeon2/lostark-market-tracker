package com.lostark.tracker.common.role;

import org.springframework.context.annotation.Conditional;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 이 빈을 어느 역할의 프로세스에서 등록할지 정한다. {@link AppRole#ALL}로 뜬 프로세스에는 항상 등록된다.
 *
 * <p>일을 시작시키는 빈에만 붙인다. 컨트롤러는 {@link AppRole#API}, 예약 작업과 기동 러너는 {@link AppRole#WORKER}다.
 * 이들이 부르는 서비스·저장소는 스스로 움직이지 않으므로 두 역할이 함께 쓴다. 빠뜨리면 {@code AppRoleTest}가 실패한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Conditional(OnRoleCondition.class)
public @interface RunsOn {

    AppRole value();
}
