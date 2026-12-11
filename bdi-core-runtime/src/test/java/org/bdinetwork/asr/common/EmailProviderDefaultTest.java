package org.bdinetwork.asr.common;

import java.util.Map;

import org.bdinetwork.asr.onboarding.FakeEmailProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/// With no mail plugin and no `@Mock` double, [EmailProvider] resolves to Core's [LoggingEmailProvider]. The fixtures'
/// [FakeEmailProvider] is excluded from this app, because as a `@Mock` it would otherwise hide the default.
@QuarkusTest
@TestProfile(EmailProviderDefaultTest.WithoutMockProvider.class)
class EmailProviderDefaultTest {

    public static class WithoutMockProvider implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.arc.exclude-types", FakeEmailProvider.class.getName());
        }
    }

    @Test
    @DisplayName("Core starts without a mail plugin and resolves its logging default")
    void emailProvider_withoutPlugin_isTheLoggingDefault() {
        var provider = Arc.container().instance(EmailProvider.class);

        assertThat(provider.isAvailable()).isTrue();
        assertThat(provider.getBean().getBeanClass()).isEqualTo(LoggingEmailProvider.class);
    }
}
