package org.bdinetwork.asr.governance;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;

import org.jboss.resteasy.reactive.multipart.FileUpload;

/// A minimal [FileUpload] backing a PDF-shaped file actually written to disk, so
/// [TermsAndConditionsService.create]'s magic-bytes sniff and its read of `uploadedFile()` both have something real to
/// read. Shared by every governance test that needs an upload without a real HTTP request.
public final class FakePdfUpload implements FileUpload {

    private final Path path;
    private final String fileName;

    private FakePdfUpload(Path path, String fileName) {
        this.path = path;
        this.fileName = fileName;
    }

    /// Writes `fileName` under `tempDir`, starting with the PDF magic bytes [TermsAndConditionsService] sniffs for, and
    /// wraps it as a [FileUpload].
    public static FileUpload writtenTo(File tempDir, String fileName) throws IOException {
        var path = Path.of(tempDir.getAbsolutePath(), fileName);
        Files.writeString(path, "%PDF-1.5 test content", StandardCharsets.US_ASCII);
        return new FakePdfUpload(path, fileName);
    }

    @Override
    public String name() {
        return "file";
    }

    @Override
    public Path filePath() {
        return path;
    }

    @Override
    public String fileName() {
        return fileName;
    }

    @Override
    public long size() {
        try {
            return Files.size(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String contentType() {
        return "application/pdf";
    }

    @Override
    public String charSet() {
        return "";
    }

    @Override
    public MultivaluedMap<String, String> getHeaders() {
        return new MultivaluedHashMap<>();
    }
}
