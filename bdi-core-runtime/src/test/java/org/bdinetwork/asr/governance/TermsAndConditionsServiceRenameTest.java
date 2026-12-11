package org.bdinetwork.asr.governance;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.governance.exceptions.DuplicateTermsAndConditionsVersionException;
import org.jboss.resteasy.reactive.multipart.FileUpload;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

import io.quarkus.test.junit.QuarkusTest;

/// Proves `update()`'s rename shares the upload path's duplicate-(version, locale) guard: a rename that
/// collides answers with the same [DuplicateTermsAndConditionsVersionException] `create()` throws, not an unhandled 500.
/// Exercises the pre-check; the race condition is covered by [TermsAndConditionsServiceRenameRaceTest].
@QuarkusTest
@Tag("requires-database")
class TermsAndConditionsServiceRenameTest {

    @Inject
    TermsAndConditionsService service;

    @SuppressWarnings("NullAway.Init") // JUnit injects @TempDir before each test
    @TempDir
    File tempDir;

    @Test
    void update_renameOntoAnotherVersionsLocalePair_throwsDuplicateException() throws IOException {
        var actor = new Actor(UUID.randomUUID());
        var first = service.create(actor, "rename-src-1.0.0", "en", fakePdfUpload("first.pdf"));
        var second = service.create(actor, "rename-dst-1.0.0", "en", fakePdfUpload("second.pdf"));

        assertThatExceptionOfType(DuplicateTermsAndConditionsVersionException.class)
                .isThrownBy(() -> service.update(first.id(), second.version()));
    }

    @Test
    void update_renameOntoItsOwnCurrentVersion_isANoOpThatSucceeds() throws IOException {
        var actor = new Actor(UUID.randomUUID());
        var created = service.create(actor, "self-rename-1.0.0", "en", fakePdfUpload("self.pdf"));

        assertThatNoException().isThrownBy(() -> service.update(created.id(), created.version()));
        assertThat(service.update(created.id(), created.version()).version()).isEqualTo(created.version());
    }

    private FileUpload fakePdfUpload(String fileName) throws IOException {
        return FakePdfUpload.writtenTo(tempDir, fileName);
    }
}
