package org.bdinetwork.asr.testsupport;

import java.nio.file.Files;
import java.nio.file.Path;

/// Resolves a file a source-scanning test reads by path against this module's directory, whatever directory the JVM
/// was started in. The anchor is `target/test-classes`, walked up to the nearest directory holding a `pom.xml`.
public final class ModuleFiles {

    private static final Path MODULE_DIRECTORY = locateModuleDirectory();

    private ModuleFiles() {
    }

    /// @param relativePath slash-separated path relative to the module directory; may climb to a sibling module
    /// @return the absolute, normalised path
    public static Path at(String relativePath) {
        return MODULE_DIRECTORY.resolve(relativePath).normalize();
    }

    private static Path locateModuleDirectory() {
        Path start;
        try {
            start = Path.of(ModuleFiles.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot anchor module paths on " + ModuleFiles.class, e);
        }
        for (Path candidate = start; candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("pom.xml"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("No directory holding a pom.xml above " + start);
    }
}
