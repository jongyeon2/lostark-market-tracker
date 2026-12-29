package com.lostark.tracker.item.service;

import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 실제 설정 파일로 {@link CatalogReconciler}가 만들어지는지 확인한다. 설정이 틀리면 worker가 기동하지 못하는데, 이 빈은
 * 통합 테스트({@code test} 프로필)에서 만들어지지 않아 여기서만 드러난다.
 */
@ExtendWith(OutputCaptureExtension.class)
class CatalogReconcilerConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withBean(TrackedItemRepository.class, () -> mock(TrackedItemRepository.class))
            .withUserConfiguration(CatalogReconciler.class);

    @ParameterizedTest
    @ValueSource(strings = {"prod", "dev", "seed"})
    void appliesTheList(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            context.getBean(CatalogReconciler.class).run(null);

            verify(context.getBean(TrackedItemRepository.class)).saveAll(anyIterable());
        });
    }

    @Test
    void onlyComparesWhenApplyIsTurnedOff(CapturedOutput output) {
        runner.withPropertyValues("spring.profiles.active=prod", "catalog.apply=false").run(context -> {
            context.getBean(CatalogReconciler.class).run(null);

            assertThat(output).contains("watchlist compared, not applied");
            verify(context.getBean(TrackedItemRepository.class), never()).saveAll(anyIterable());
        });
    }

    @Test
    void doesNotRunInTests() {
        runner.withPropertyValues("spring.profiles.active=test")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(CatalogReconciler.class));
    }
}
