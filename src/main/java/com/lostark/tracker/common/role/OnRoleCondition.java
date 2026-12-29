package com.lostark.tracker.common.role;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** {@link RunsOn}이 붙은 빈을 지금 프로세스의 {@link AppRole}에 맞을 때만 등록한다. */
class OnRoleCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        AppRole required = metadata.getAnnotations().get(RunsOn.class).getEnum("value", AppRole.class);
        return AppRole.from(context.getEnvironment()).covers(required);
    }
}
