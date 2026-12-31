package com.lostark.tracker.common.role;

import com.lostark.tracker.collection.service.CollectionRecordCleaner;
import com.lostark.tracker.collection.service.DetailStatsBackfillRunner;
import com.lostark.tracker.collection.service.PriceCollector;
import com.lostark.tracker.event.service.UpdateEventRegistrar;
import com.lostark.tracker.item.service.CatalogReconciler;
import com.lostark.tracker.news.service.NewsPoller;
import com.lostark.tracker.seed.SeedDataRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.util.Arrays;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 역할마다 어떤 빈이 등록되는지 검증한다. 컴포넌트를 훑기만 하므로 DB가 필요 없다.
 *
 * <p>이름이 아니라 종류(컨트롤러 / 예약 작업·기동 러너)로 검사한다. 그래서 새 컨트롤러나 새 예약 작업에
 * {@link RunsOn}을 빠뜨려도 여기서 걸린다. 다만 컴포넌트 클래스만 보므로, {@code @Bean} 메서드로 만든 러너와
 * {@code @EventListener}로 시작하는 작업은 잡지 못한다.
 */
class AppRoleTest {

    private static final Predicate<Class<?>> IS_CONTROLLER =
            type -> AnnotatedElementUtils.hasAnnotation(type, Controller.class);

    private static final Predicate<Class<?>> STARTS_WORK =
            type -> ApplicationRunner.class.isAssignableFrom(type)
                    || CommandLineRunner.class.isAssignableFrom(type)
                    || Arrays.stream(ReflectionUtils.getAllDeclaredMethods(type)).anyMatch(method ->
                            !AnnotatedElementUtils.getMergedRepeatableAnnotations(method, Scheduled.class).isEmpty());

    @Test
    void apiServesRequestsAndStartsNoWork() {
        Set<Class<?>> components = componentsFor("api");

        assertThat(components).filteredOn(STARTS_WORK).isEmpty();
        assertThat(components).filteredOn(IS_CONTROLLER).hasSize(14);
    }

    @Test
    void workerStartsAllWorkAndServesNoRequests() {
        Set<Class<?>> components = componentsFor("worker");

        assertThat(components).filteredOn(IS_CONTROLLER).isEmpty();
        assertThat(components).filteredOn(STARTS_WORK).containsExactlyInAnyOrder(
                PriceCollector.class, DetailStatsBackfillRunner.class, CollectionRecordCleaner.class, NewsPoller.class,
                CatalogReconciler.class, SeedDataRunner.class, UpdateEventRegistrar.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"all", "ALL", " all "})
    void allDoesBoth(String role) {
        assertThat(componentsFor(role))
                .containsAll(componentsFor("api"))
                .containsAll(componentsFor("worker"));
    }

    @Test
    void defaultsToAllWhenTheRoleIsNotSet() {
        assertThat(componentsFor(null)).isEqualTo(componentsFor("all"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wroker", ""})
    void refusesToStartWithAnUnknownRole(String role) {
        assertThatThrownBy(() -> componentsFor(role)).hasStackTraceContaining("app.role");
    }

    private static Set<Class<?>> componentsFor(String role) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "seed"); // 프로필로 갈리는 러너까지 모두 본다
        if (role != null) {
            environment.setProperty(AppRole.PROPERTY, role);
        }
        return new ClassPathScanningCandidateComponentProvider(true, environment)
                .findCandidateComponents("com.lostark.tracker").stream()
                .map(definition -> ClassUtils.resolveClassName(definition.getBeanClassName(), null))
                .collect(Collectors.toSet());
    }
}
