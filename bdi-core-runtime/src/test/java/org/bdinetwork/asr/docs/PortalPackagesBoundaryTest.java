package org.bdinetwork.asr.docs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/// Tier-one source-closure checks for the two reusable portal packages.
class PortalPackagesBoundaryTest {

    private static final Path REPOSITORY_ROOT = ModuleFiles.at("..");
    private static final Path CORE_UI = REPOSITORY_ROOT.resolve("portal-shared/src");
    private static final List<Path> PORTALS = List.of(
            REPOSITORY_ROOT.resolve("portal-admin"),
            REPOSITORY_ROOT.resolve("portal-participant"));
    private static final Map<String, String> PACKAGE_NAMES = Map.of(
            "portal-admin", "@basic-data-infrastructure/admin-portal",
            "portal-participant", "@basic-data-infrastructure/participant-portal");
    private static final List<String> SUFFIXES = List.of("", ".ts", ".vue", ".json", ".d.ts", "/index.ts");
    private static final Pattern ALIAS_IMPORT = Pattern
            .compile("\\b(?:from\\s+|import\\s*(?:\\(\\s*)?)(['\"])@/([^'\"]+)\\1");

    @Test
    void portalPackages_declarePublicSourceAndRuntimePeers() throws IOException {
        for (Path portal : PORTALS) {
            String packageName = Files.readString(portal.resolve("package.json"));

            assertThat(packageName).as("%s package manifest", portal.getFileName())
                    .contains("\"name\": \"" + PACKAGE_NAMES.get(portal.getFileName().toString()) + "\"")
                    .contains("\"src\"")
                    .contains("\"peerDependencies\"")
                    .contains("\"vue\"")
                    .contains("\"vue-router\"");
        }
    }

    @Test
    void portalSources_resolveAliasesWithinTheirArtifactGraph() throws IOException {
        List<String> unresolved = new ArrayList<>();
        for (Path portal : PORTALS) {
            Path sourceRoot = portal.resolve("src");
            try (var files = Files.walk(sourceRoot)) {
                for (Path source : files.filter(Files::isRegularFile)
                        .filter(PortalPackagesBoundaryTest::isTypeScriptOrVue).toList()) {
                    Matcher imports = ALIAS_IMPORT.matcher(Files.readString(source));
                    while (imports.find()) {
                        String target = imports.group(2);
                        if (!resolves(sourceRoot, target) && !resolves(CORE_UI, target)) {
                            unresolved.add(portal.getFileName() + "/" + sourceRoot.relativize(source)
                                    + " -> @/" + target);
                        }
                    }
                }
            }
        }

        assertThat(unresolved).isEmpty();
    }

    private static boolean isTypeScriptOrVue(Path path) {
        String fileName = path.getFileName().toString();
        return fileName.endsWith(".ts") || fileName.endsWith(".vue");
    }

    private static boolean resolves(Path sourceRoot, String target) {
        Path base = sourceRoot.resolve(target);
        return SUFFIXES.stream().map(suffix -> Path.of(base + suffix)).anyMatch(Files::isRegularFile);
    }
}
