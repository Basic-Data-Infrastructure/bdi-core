package org.bdinetwork.asr.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class LoggingEmailProviderTest {

    private final LoggingEmailProvider provider = new LoggingEmailProvider();

    @Test
    @DisplayName("sending logs and never throws")
    void send_neverThrows() {
        assertThatCode(() -> provider.send(new EmailRequest("a@acme.example", "Hello", "t.html", Map.of())))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("an address without a domain does not break the log line")
    void send_addressWithoutDomain_neverThrows() {
        assertThatCode(() -> provider.send(new EmailRequest("no-at-sign", "Hello", "t.html", Map.of())))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("the log line carries the template id and recipient domain, never the full address")
    void send_logsTemplateAndDomainButNotTheAddress() {
        List<String> messages = new ArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                String message = record.getMessage();
                Object[] parameters = record.getParameters();
                messages.add(parameters == null || parameters.length == 0 ? message
                        : java.text.MessageFormat.format(message, parameters));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(LoggingEmailProvider.class.getName());
        logger.addHandler(capture);
        try {
            provider.send(new EmailRequest("jane.doe@acme.example", "Hello", "welcome.html", Map.of()));
        } finally {
            logger.removeHandler(capture);
        }

        assertThat(messages).singleElement().satisfies(line -> {
            assertThat(line).contains("welcome.html").contains("acme.example");
            assertThat(line).doesNotContain("jane.doe");
        });
    }
}
