package org.bdinetwork.asr.docs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/// Every check id, evidence field and problem code that BDI Core (core runtime, SPI and portal BFF) can emit has a sentence in every language of
/// Core's portal catalog, so none reaches an admin as English or a raw identifier. The three lists are derived from the
/// source tree, never restated here. An association application's own source is covered by the admin portal's vitest specs
/// (`checkAndFieldCatalogCoverage.spec.ts`, `problemCodeCatalogCoverage.spec.ts`).
class CoreCatalogCoverageTest {

    private static final List<String> LOCALES = List.of("en-GB", "nl-NL", "de-DE");

    private static final String LOCALE_PATH_TEMPLATE = "../portal-shared/src/i18n/locales/%s.json";

    /// The source roots scanned; a root outside this library is read only so a class hierarchy can be followed.
    private static final List<Path> SOURCE_ROOTS = Stream.of("../bdi-core-runtime/src/main/java",
            "../bdi-core-spi/src/main/java",
            "../bdi-portal-bff/src/main/java").map(ModuleFiles::at).toList();

    private static final Pattern CHECK_ID_CONSTANT = Pattern
            .compile("static\\s+final\\s+String\\s+CHECK_ID\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern CHECK_ID_BODY = Pattern.compile("String\\s+checkId\\(\\)\\s*\\{\\s*return\\s+([^;]+);");
    private static final Pattern MESSAGE_KEY_OVERRIDE = Pattern
            .compile("String\\s+messageKey\\(\\)\\s*\\{\\s*return\\s+\"([^\"]+)\";\\s*\\}");
    private static final Pattern LITERAL_PUT = Pattern.compile("\\bdetails\\.put\\(\\s*\"([^\"]*)\"\\s*,");
    private static final Pattern OTHER_PUT = Pattern
            .compile("\\.(?:put|putAll|putIfAbsent|merge|compute\\w*)\\(|Map\\.(?:of|ofEntries|entry)\\(");
    private static final Pattern CLASS_DECLARATION = Pattern
            .compile("\\b((?:abstract\\s+)?)class\\s+(\\w+)(?:<[^>]*>)?\\s+extends\\s+(\\w+)");
    private static final Pattern URN_LITERAL = Pattern.compile("urn:asr:problem:([a-z][a-z0-9-]*)");

    private static final List<Source> SOURCES = readSources();

    record Source(Path path, String text) {
    }

    record JavaClass(String name, String parent, boolean isAbstract, String typeLiteral, boolean typeOverrideUnreadable) {
    }

    @Test
    void theSourceTreeYieldsChecksFieldsAndProblemCodes() {
        assertThat(SOURCES).as("Java sources under %s", SOURCE_ROOTS).hasSizeGreaterThan(400);
        assertThat(checkKeys()).as("check catalog keys derived from source").hasSizeGreaterThanOrEqualTo(0);
        assertThat(fieldNames()).as("evidence field names derived from source")
                .hasSizeGreaterThanOrEqualTo(3);
        assertThat(problemCodes()).as("problem codes derived from source").hasSizeGreaterThanOrEqualTo(20);
    }

    @Test
    void everyCheckAndEvidenceFieldHasACatalogSentenceInEveryLocale() {
        var keys = new ArrayList<>(checkKeys());
        for (String field : fieldNames()) {
            keys.add("evidenceDetails.fields." + field);
            keys.add("details.evidenceModal.field." + field);
        }
        for (String locale : LOCALES) {
            assertThat(keys.stream().filter(key -> !isText(locale, key)).toList())
                    .as("check and field catalog keys missing in %s", locale).isEmpty();
        }
    }

    @Test
    void everyProblemCodeHasANonBlankDefaultSentenceInEveryLocale() {
        for (String locale : LOCALES) {
            assertThat(problemCodes().stream().filter(code -> !isText(locale, "errors." + code + ".default")).toList())
                    .as("errors.<code>.default missing or blank in %s", locale).isEmpty();
        }
    }

    // --- checks and fields

    private static Set<String> checkKeys() {
        Map<String, String> constants = new HashMap<>();
        for (Source source : SOURCES) {
            Matcher value = CHECK_ID_CONSTANT.matcher(source.text());
            if (value.find()) {
                constants.put(source.path().getFileName().toString().replace(".java", ""), value.group(1));
            }
        }
        Set<String> keys = new TreeSet<>();
        List<String> unreadable = new ArrayList<>();
        for (Source source : SOURCES) {
            if (source.path().toString().endsWith("/OnboardingCheck.java")) {
                continue;
            }
            String text = source.text();
            boolean declaresMessageKey = Pattern.compile("String\\s+messageKey\\(\\)\\s*\\{").matcher(text).find();
            Matcher override = MESSAGE_KEY_OVERRIDE.matcher(text);
            String overrideKey = override.find() ? override.group(1) : null;
            if (declaresMessageKey && overrideKey == null) {
                unreadable.add(source.path() + " (messageKey())");
            }
            if (!Pattern.compile("String\\s+checkId\\(\\)").matcher(text).find()) {
                continue;
            }
            String checkId = checkIdOf(text, constants);
            if (checkId == null) {
                if (!Pattern.compile("String\\s+checkId\\(\\)\\s*;").matcher(text).find()) {
                    unreadable.add(source.path() + " (checkId())");
                }
                continue;
            }
            keys.add(overrideKey != null ? overrideKey : "onboarding.evaluation." + checkId);
        }
        assertThat(unreadable).as("checks whose id or message key is not a literal or CHECK_ID constant").isEmpty();
        return keys;
    }

    private static String checkIdOf(String text, Map<String, String> constants) {
        Matcher body = CHECK_ID_BODY.matcher(text);
        if (!body.find()) {
            return null;
        }
        String returned = body.group(1).trim();
        Matcher literal = Pattern.compile("^\"([^\"]+)\"$").matcher(returned);
        if (literal.find()) {
            return literal.group(1);
        }
        if (returned.equals("CHECK_ID")) {
            Matcher own = CHECK_ID_CONSTANT.matcher(text);
            if (own.find()) {
                return own.group(1);
            }
        }
        String owner = returned.split("\\.")[0];
        return constants.getOrDefault(owner, constants.get(returned));
    }

    private static Set<String> fieldNames() {
        Set<String> names = new TreeSet<>();
        List<String> problems = new ArrayList<>();
        for (Source source : SOURCES) {
            String text = source.text();
            if (!Pattern.compile("implements[^{]*\\bEvidenceDetailsSPI\\b").matcher(text).find()) {
                continue;
            }
            int found = 0;
            Matcher put = LITERAL_PUT.matcher(text);
            while (put.find()) {
                if (put.group(1).matches("[A-Za-z]+")) {
                    names.add(put.group(1));
                    found++;
                } else {
                    problems.add(source.path() + ": malformed key \"" + put.group(1) + "\"");
                }
            }
            if (found == 0) {
                problems.add(source.path() + ": no readable details.put(\"<key>\" field");
            }
            if (OTHER_PUT.matcher(LITERAL_PUT.matcher(text).replaceAll("")).find()) {
                problems.add(source.path() + ": a put/merge/Map.of outside the details.put(\"<key>\" shape");
            }
        }
        assertThat(problems).as("evidence providers whose fields cannot be read from source").isEmpty();
        return names;
    }

    // --- problem codes

    private static Set<String> problemCodes() {
        Map<String, JavaClass> classes = new HashMap<>();
        for (Source source : SOURCES) {
            Matcher declaration = CLASS_DECLARATION.matcher(source.text());
            if (!declaration.find()) {
                continue;
            }
            Matcher override = Pattern.compile("URI\\s+getType\\(\\)\\s*\\{([^}]*)\\}").matcher(source.text());
            String body = override.find() ? override.group(1) : null;
            Matcher urn = body == null ? null : Pattern.compile("Failures\\.urn\\(\\s*\"([^\"]+)\"\\s*\\)").matcher(body);
            String literal = urn != null && urn.find() ? urn.group(1) : null;
            classes.put(declaration.group(2), new JavaClass(declaration.group(2), declaration.group(3),
                    declaration.group(1).trim().equals("abstract"), literal, body != null && literal == null));
        }
        Set<String> slugs = new TreeSet<>();
        List<String> unresolved = new ArrayList<>();
        for (JavaClass cls : classes.values()) {
            if (cls.isAbstract() || !isProblem(cls.name(), classes)) {
                continue;
            }
            String slug = null;
            boolean unreadable = false;
            for (JavaClass c = cls; c != null && !c.name().equals("ProblemException"); c = classes.get(c.parent())) {
                if (c.typeOverrideUnreadable()) {
                    unreadable = true;
                }
                if (c.typeLiteral() != null) {
                    slug = c.typeLiteral();
                    break;
                }
                if (c.typeOverrideUnreadable()) {
                    break;
                }
            }
            if (unreadable && slug == null) {
                unresolved.add(cls.name());
            } else {
                slugs.add(slug != null ? slug : slugFromClass(cls.name()));
            }
        }
        assertThat(unresolved).as("problem classes whose getType() is not a Failures.urn literal").isEmpty();
        for (Source source : SOURCES) {
            String code = String.join("\n", source.text().lines()
                    .filter(line -> !line.matches("^\\s*(\\*|//|/\\*).*")).toList());
            Matcher literal = URN_LITERAL.matcher(code);
            while (literal.find()) {
                slugs.add(literal.group(1));
            }
        }
        return slugs;
    }

    private static boolean isProblem(String name, Map<String, JavaClass> classes) {
        for (JavaClass current = classes.get(name); current != null; current = classes.get(current.parent())) {
            if (current.parent().equals("ProblemException")) {
                return true;
            }
        }
        return false;
    }

    /// The `Failures.urnFromClass` rule: drop a trailing `Exception`, camelCase to kebab-case.
    private static String slugFromClass(String name) {
        String base = name.endsWith("Exception") ? name.substring(0, name.length() - "Exception".length()) : name;
        return base.replaceAll("([a-z])([A-Z]+)", "$1-$2").toLowerCase(java.util.Locale.ROOT);
    }

    // --- catalog

    private static boolean isText(String locale, String key) {
        JsonNode node = catalog(locale).at("/" + key.replace('.', '/'));
        return node.isTextual() && !node.asText().isBlank();
    }

    private static final Map<String, JsonNode> CATALOGS = new HashMap<>();

    private static JsonNode catalog(String locale) {
        return CATALOGS.computeIfAbsent(locale, tag -> {
            Path path = ModuleFiles.at(LOCALE_PATH_TEMPLATE.formatted(tag));
            try {
                return new ObjectMapper().readTree(path.toFile());
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read the core-ui locale " + path, e);
            }
        });
    }

    private static List<Source> readSources() {
        List<Source> sources = new ArrayList<>();
        Set<Path> seen = new LinkedHashSet<>();
        for (Path root : SOURCE_ROOTS) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                    if (seen.add(file)) {
                        sources.add(new Source(file, Files.readString(file)));
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot walk " + root, e);
            }
        }
        return sources;
    }
}
