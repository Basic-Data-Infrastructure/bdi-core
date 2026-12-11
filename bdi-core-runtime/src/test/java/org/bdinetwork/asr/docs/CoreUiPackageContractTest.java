package org.bdinetwork.asr.docs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/// The package contract of `@basic-data-infrastructure/core-ui` and the check that no association's own endpoints leak into the shared
/// portal packages. Core-side: it reads `portal-shared`, `portal-admin` and `portal-participant` source, which travel
/// with BDI Core. Whether an association's portals consume the package is that association's application's to test.
class CoreUiPackageContractTest {

    private static final Path REPOSITORY_ROOT = ModuleFiles.at("..");
    private static final Path CORE_UI = REPOSITORY_ROOT.resolve("portal-shared");
    private static final Pattern PORTAL_ALIAS_IMPORT = Pattern
            .compile("\\b(?:from\\s+|import\\s*(?:\\(\\s*)?)(['\"])@/[^'\"]+\\1");

    /// An association-prefixed, per-country intake endpoint such as `onboarding/acme-nl`.
    private static final Pattern ASSOCIATION_INTAKE_ENDPOINT = Pattern.compile("onboarding/[a-z][a-z0-9]*-(nl|be|de)\\b");

    @Test
    void coreUi_declaresPackagedSourceAndApiGeneration() throws IOException {
        Path manifest = CORE_UI.resolve("package.json");

        assertThat(manifest).isRegularFile();
        assertThat(Files.readString(manifest)).contains(
                "\"name\": \"@basic-data-infrastructure/core-ui\"",
                "\"src\"",
                "\"openapi/openapi.json\"",
                "\"scripts/generate-api-types.mjs\"",
                "\"./*\": \"./src/*\"",
                "\"prepack\": \"npm run generate:api\"",
                "\"peerDependencies\": {");
        assertThat(CORE_UI.resolve("src/theme/tokens.css")).isRegularFile();
        assertThat(CORE_UI.resolve("openapi/openapi.json")).isRegularFile();
        assertThat(CORE_UI.resolve("scripts/generate-api-types.mjs")).isRegularFile();
    }

    @Test
    void sharedSources_doNotImportThroughPortalAliases() throws IOException {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(CORE_UI.resolve("src"))) {
            for (Path source : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".ts") || path.toString().endsWith(".vue")).toList()) {
                Matcher imports = PORTAL_ALIAS_IMPORT.matcher(Files.readString(source));
                while (imports.find()) {
                    violations.add(CORE_UI.relativize(source) + " -> " + imports.group());
                }
            }
        }

        assertThat(violations).isEmpty();
    }

    /// An association's own per-country intake endpoints (`/v1/onboarding/<association>-<country>`) are called and typed
    /// from that association's applications only: a shared portal package that names one would ship that association to
    /// every other. Generated types are left out of the walk; the committed snapshot they come from is checked instead.
    /// Association names and branding in the shared packages are the library isolation check's to find.
    @Test
    void sharedPortalPackages_callNoAssociationIntakeEndpoint() throws IOException {
        assertThat(Files.readString(CORE_UI.resolve("openapi/openapi.json")))
                .as("core-ui's OpenAPI snapshot is the Core part; `npm run sync-api` moves association paths to the portals")
                .doesNotContainPattern(ASSOCIATION_INTAKE_ENDPOINT);

        List<String> violations = new ArrayList<>();
        for (Path packageSource : List.of(CORE_UI.resolve("src"), REPOSITORY_ROOT.resolve("portal-admin/src"),
                REPOSITORY_ROOT.resolve("portal-participant/src"))) {
            try (var files = Files.walk(packageSource)) {
                for (Path source : files.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".ts") || path.toString().endsWith(".vue"))
                        .filter(path -> !path.getFileName().toString().endsWith(".gen.d.ts")).toList()) {
                    if (ASSOCIATION_INTAKE_ENDPOINT.matcher(Files.readString(source)).find()) {
                        violations.add(REPOSITORY_ROOT.relativize(source).toString());
                    }
                }
            }
        }

        assertThat(violations).isEmpty();
    }
}
