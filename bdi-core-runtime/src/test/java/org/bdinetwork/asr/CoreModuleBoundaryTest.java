package org.bdinetwork.asr;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.bdinetwork.asr.fixture.consumer.SeamBreaker;
import org.bdinetwork.asr.fixture.modalpha.AlphaRoot;
import org.bdinetwork.asr.fixture.modbeta.BetaRoot;
import org.bdinetwork.asr.fixture.samplemod.internal.HiddenType;
import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/// Enforces the module seam pattern (ADR-00022) and cycle freedom (ADR-00022 Amendment 1) for the modules this library
/// owns, plus the query-string guard that reads this library's own source. Runs in the library's own test phase, so the
/// association application's build never reads library source from disk; asr-service keeps a bytecode-only seam and cycle rule
/// over the jars (`ModuleBoundaryTest`).
///
/// See `ModuleBoundaryTest` in asr-service for the full rationale of the two-graph model and the bytecode-only,
/// JPQL-invisible limitation that [#queryStringsNameNoOtherModulesEntity] closes.
@AnalyzeClasses(packages = { "org.bdinetwork" }, importOptions = ImportOption.DoNotIncludeTests.class)
class CoreModuleBoundaryTest {

    /// Module roots this library owns and enforces.
    private static final String[] MODULES = { "org.bdinetwork.asr.audit", "org.bdinetwork.asr.onboarding",
            "org.bdinetwork.asr.backgroundtask", "org.bdinetwork.asr.attribute", "org.bdinetwork.asr.participant",
            "org.bdinetwork.asr.document", "org.bdinetwork.asr.governance" };

    /// Every module owns its package under this module's own production root.
    private static final String SOURCE_ROOT = "src/main/java";

    /// Modules whose entities a query string must not name from another module: this library's own.
    private static final String[] ENTITY_OWNERS = MODULES;

    /// Data-graph module pairs the admission decision accepts rather than cuts (TDR-CORE-0053), keyed by the unordered
    /// pair and carrying the reason it is tolerated. An entry here excuses [#assertAcyclic] only from the direct `a -> b
    /// -> a` round trip between the two named modules, nothing else.
    private static final Map<Set<String>, String> ALLOWED_DATA_CYCLES = Map.of(
            Set.of("org.bdinetwork.asr.participant", "org.bdinetwork.asr.onboarding"),
            "ADR-00031 §2 (ParticipantAdmission.admit(OnboardingRequest, Actor) -> Participant) and TDR-CORE-0053, which "
                    + "accepts this residual participant <-> onboarding pair rather than cutting it (Option 3 stays "
                    + "on the shelf).");

    /// Seam sub-packages, relative to a module root. The root package itself is always seam. `entity` is the published
    /// persistence zone (ADR-00022 Amendment 1): a whitelisted seam sub-package other modules may hold associations to.
    private static final String[] SEAM_SUBPACKAGES = { "dto", "exceptions", "entity" };

    /// Behavior-seam sub-packages: the subset of the seam that carries **behavior** rather than data. Used to build the
    /// behavior dependency graph; `entity` is intentionally excluded (it feeds the data graph instead).
    private static final String[] BEHAVIOR_SUBPACKAGES = { "dto", "exceptions" };

    /// From outside a module, only its seam is reachable: root types (package `M`, no trailing `..`) plus `M.dto..`,
    /// `M.exceptions..` and `M.entity..`. Everything else in `M` (its `internal..` and `rest..`) is module-private.
    @ArchTest
    static void onlySeamReachableAcrossModules(JavaClasses classes) {
        for (String module : MODULES) {
            seamRule(module).check(classes);
        }
    }

    /// The behavior graph — cross-module dependencies that target module roots, `M.dto..` and `M.exceptions..` — must
    /// be free of cycles.
    @ArchTest
    static void behaviorGraphIsCycleFree(JavaClasses classes) {
        assertAcyclic(buildModuleGraph(classes, MODULES, false), "behavior", Map.of());
    }

    /// The data graph — cross-module dependencies that target a module's published-entity zone (`M.entity..`) — must be
    /// free of cycles, except for the pairs named in [#ALLOWED_DATA_CYCLES] (see the class javadoc "Enforcement
    /// status"). Otherwise guards the data graph exactly as [#behaviorGraphIsCycleFree] guards the behavior graph.
    @ArchTest
    static void dataGraphIsCycleFree(JavaClasses classes) {
        assertAcyclic(buildModuleGraph(classes, MODULES, true), "data", ALLOWED_DATA_CYCLES);
    }

    private static ArchRule seamRule(String module) {
        // Seam allow-set for this module: the root package only (no ".."), plus each seam sub-package tree.
        String[] seam = new String[SEAM_SUBPACKAGES.length + 1];
        seam[0] = module; // root package ONLY — no trailing ".." so sub-packages are excluded
        for (int i = 0; i < SEAM_SUBPACKAGES.length; i++) {
            seam[i + 1] = module + "." + SEAM_SUBPACKAGES[i] + "..";
        }

        // dependOnClassesThat, not accessClassesThat: a dependency check also catches type references — fields, method
        // signatures, generics, annotations — where an access check only sees calls and field accesses. A module
        // aggregate leaking through a signature is as much a boundary breach as a call into it.
        return noClasses().that().resideOutsideOfPackage(module + "..").should()
                .dependOnClassesThat(resideInAPackage(module + "..").and(not(resideInAnyPackage(seam)))).as("Only "
                        + module + " (root) + " + String.join(", ", SEAM_SUBPACKAGES) + " form the seam of " + module);
    }

    /// Builds a directed graph over [#MODULES]. A node is a module; an edge `A -> B` means some class in module `A`
    /// depends on a class in module `B`'s counted zone. When {@code dataGraph} is true only dependencies targeting
    /// `B.entity..` are counted; otherwise only dependencies targeting `B`'s behavior seam (root + `dto` + `exceptions`)
    /// are counted. Dependencies to non-seam zones are ignored here — [#onlySeamReachableAcrossModules] forbids them.
    private static Map<String, Set<String>> buildModuleGraph(JavaClasses classes, String[] modules, boolean dataGraph) {
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        for (String module : modules) {
            graph.put(module, new LinkedHashSet<>());
        }
        for (JavaClass origin : classes) {
            String from = owningModule(origin.getPackageName(), modules);
            if (from == null) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                String targetPackage = dependency.getTargetClass().getPackageName();
                String to = owningModule(targetPackage, modules);
                if (to == null || to.equals(from)) {
                    continue;
                }
                if (dataGraph ? inEntityZone(targetPackage, to) : inBehaviorZone(targetPackage, to)) {
                    Objects.requireNonNull(graph.get(from), "graph is pre-populated with every module").add(to);
                }
            }
        }
        return graph;
    }

    /// Returns the module in {@code modules} that owns {@code packageName}, or {@code null} if none does.
    private static @Nullable String owningModule(String packageName, String[] modules) {
        for (String module : modules) {
            if (packageName.equals(module) || packageName.startsWith(module + ".")) {
                return module;
            }
        }
        return null;
    }

    private static boolean inEntityZone(String packageName, String module) {
        String entity = module + ".entity";
        return packageName.equals(entity) || packageName.startsWith(entity + ".");
    }

    private static boolean inBehaviorZone(String packageName, String module) {
        if (packageName.equals(module)) {
            return true; // module root
        }
        for (String sub : BEHAVIOR_SUBPACKAGES) {
            String zone = module + "." + sub;
            if (packageName.equals(zone) || packageName.startsWith(zone + ".")) {
                return true;
            }
        }
        return false;
    }

    /// Fails if {@code graph} has any elementary cycle that is not exactly the two-node cycle `[a, b, a]` of an
    /// allow-listed pair `{a, b}`. Every elementary cycle in the graph is enumerated ([#elementaryCycles]) and checked
    /// on its own shape; an allow-listed pair only ever excuses **that** cycle — the direct `a -> b -> a` round trip
    /// named in {@code allowedCycles} — never a longer cycle that merely routes through one of its edges, because that
    /// longer cycle is itself enumerated and checked independently rather than becoming unreachable once the pair's
    /// edges are excused. [#staleAllowListEntryIsReported] separately guards against an allow-list entry that names a
    /// pair the graph never actually cycles through.
    private static void assertAcyclic(
            Map<String, Set<String>> graph,
            String label,
            Map<Set<String>, String> allowedCycles) {
        for (List<String> cycle : elementaryCycles(graph)) {
            if (exactAllowedTwoNodeCycle(cycle, allowedCycles.keySet()) == null) {
                throw new AssertionError(
                        "The " + label + " dependency graph has a cross-module cycle: " + String.join(" -> ", cycle));
            }
        }
    }

    /// Every elementary cycle in {@code graph} (a simple path that returns to its own start node), each returned as a
    /// closing node list `[a, b, ..., a]`. Enumerated, not just the first found: pruning an excused cycle's edges out of
    /// the graph before continuing (the previous approach) made a longer cycle that merely routed through one of those
    /// edges unreachable to the search — an allow-listed pair's excused edges can still be an interior leg of a longer,
    /// unexcused cycle, and that longer cycle has to be found on its own shape rather than disappear along with the
    /// edges it shares. The module graph is a handful of nodes, so a plain per-start-node DFS over all simple paths is
    /// adequate; it may revisit the same cycle under a different rotation (once per node it passes through), which costs
    /// nothing here — [#assertAcyclic] only needs to find one unexcused cycle, and a duplicate is exactly as excused or
    /// as damning as the original.
    private static List<List<String>> elementaryCycles(Map<String, Set<String>> graph) {
        List<List<String>> cycles = new ArrayList<>();
        for (String start : graph.keySet()) {
            Deque<String> path = new ArrayDeque<>();
            path.addLast(start);
            collectCyclesFrom(start, start, graph, path, cycles);
        }
        return cycles;
    }

    /// Depth-first search over simple paths starting and rooted at {@code start}, currently sitting at {@code node}
    /// with {@code path} the path taken so far. Records a cycle into {@code cycles} whenever an edge leads back to
    /// {@code start}; otherwise recurses into any neighbor not already on {@code path}, since revisiting one would make
    /// the path non-simple.
    private static void collectCyclesFrom(
            String start,
            String node,
            Map<String, Set<String>> graph,
            Deque<String> path,
            List<List<String>> cycles) {
        for (String next : graph.getOrDefault(node, Set.of())) {
            if (next.equals(start)) {
                List<String> cycle = new ArrayList<>(path);
                cycle.add(start);
                cycles.add(cycle);
            } else if (!path.contains(next)) {
                path.addLast(next);
                collectCyclesFrom(start, next, graph, path, cycles);
                path.removeLast();
            }
        }
    }

    /// {@code cycle} (as returned by [#elementaryCycles]: a closing node list `[a, b, a]`) is exactly the direct round
    /// trip between the two modules of some pair in {@code allowedPairs} — never merely a cycle that touches one of that
    /// pair's edges among others. Returns that pair, or {@code null} if the cycle is longer than two nodes, or its pair
    /// is not allow-listed.
    private static @Nullable Set<String> exactAllowedTwoNodeCycle(List<String> cycle, Set<Set<String>> allowedPairs) {
        if (cycle.size() != 3) {
            return null; // [a, b, a]: exactly two distinct nodes, closing back on the first
        }
        Set<String> pair = Set.of(cycle.get(0), cycle.get(1));
        return allowedPairs.contains(pair) ? pair : null;
    }

    /// The module pairs in {@code allowedCycles} that the graph does not actually carry a cycle through in both
    /// directions — a stale exemption, naming a pair that either never coupled or has since been decoupled. Exercised
    /// only by [#staleAllowListEntryIsReported] against a hand-built graph, deliberately not against this class's own
    /// live [#ALLOWED_DATA_CYCLES]: now that `Participant` has moved into `participant.entity`, the data graph carries
    /// both edges of `participant <-> onboarding` — `ParticipantAdmission.admit` and `OnboardingRequest.participant` —
    /// so applying this method to the live [#ALLOWED_DATA_CYCLES] correctly reports the entry as live, not stale,
    /// matching TDR-CORE-0053's permanent, forward-looking exemption.
    private static Set<Set<String>> staleAllowListEntries(
            Map<String, Set<String>> graph,
            Map<Set<String>, String> allowedCycles) {
        Set<Set<String>> stale = new LinkedHashSet<>();
        for (Set<String> pair : allowedCycles.keySet()) {
            List<String> nodes = new ArrayList<>(pair);
            if (nodes.size() != 2) {
                continue; // an allow-list entry is a module pair by construction; nothing else is meaningful here
            }
            boolean aToB = graph.getOrDefault(nodes.get(0), Set.of()).contains(nodes.get(1));
            boolean bToA = graph.getOrDefault(nodes.get(1), Set.of()).contains(nodes.get(0));
            if (!(aToB && bToA)) {
                stale.add(pair);
            }
        }
        return stale;
    }

    /// Finds one cycle in {@code graph} via depth-first search, returning it as a node list closing on itself (e.g.
    /// `[a, b, a]`), or {@code null} if the graph is acyclic.
    private static @Nullable List<String> firstCycle(Map<String, Set<String>> graph) {
        Set<String> visited = new LinkedHashSet<>();
        Set<String> onStack = new LinkedHashSet<>();
        Deque<String> path = new ArrayDeque<>();
        for (String node : graph.keySet()) {
            List<String> cycle = dfs(node, graph, visited, onStack, path);
            if (cycle != null) {
                return cycle;
            }
        }
        return null;
    }

    private static @Nullable List<String> dfs(
            String node,
            Map<String, Set<String>> graph,
            Set<String> visited,
            Set<String> onStack,
            Deque<String> path) {
        if (onStack.contains(node)) {
            List<String> cycle = new ArrayList<>();
            boolean collecting = false;
            for (String n : path) {
                if (n.equals(node)) {
                    collecting = true;
                }
                if (collecting) {
                    cycle.add(n);
                }
            }
            cycle.add(node);
            return cycle;
        }
        if (visited.contains(node)) {
            return null;
        }
        visited.add(node);
        onStack.add(node);
        path.addLast(node);
        for (String next : graph.getOrDefault(node, Set.of())) {
            List<String> cycle = dfs(next, graph, visited, onStack, path);
            if (cycle != null) {
                return cycle;
            }
        }
        path.removeLast();
        onStack.remove(node);
        return null;
    }

    // --- Negative tests: prove each rule actually bites on a hand-built fixture (not @ArchTest — they run against a
    // curated ClassFileImporter import of the test-only fixtures under org.bdinetwork.asr.fixture, so they never touch
    // the production @AnalyzeClasses scope above).

    /// The seam rule must reject an outside class that references a module's hidden `internal` type through a field (a
    /// type reference `accessClassesThat` would miss but `dependOnClassesThat` catches).
    @Test
    void seamRuleRejectsNonSeamCrossModuleDependency() {
        JavaClasses fixture = new ClassFileImporter().importClasses(HiddenType.class, SeamBreaker.class);
        assertThatThrownBy(() -> seamRule("org.bdinetwork.asr.fixture.samplemod").check(fixture))
                .isInstanceOf(AssertionError.class).hasMessageContaining("seam");
    }

    /// The cycle rule must reject a single-graph cycle: two fixture modules whose root types reference each other form
    /// a behavior-graph cycle, while the data graph over the same classes stays empty (control). It must also still
    /// reject that same cycle when no allow-list covers it, and tolerate it once an allow-list entry names the pair —
    /// proving [#assertAcyclic] actually consults [#ALLOWED_DATA_CYCLES]-shaped input rather than always rejecting or
    /// always passing.
    @Test
    void cycleRuleRejectsSingleGraphCycle() {
        JavaClasses fixture = new ClassFileImporter().importClasses(AlphaRoot.class, BetaRoot.class);
        String[] fixtureModules = { "org.bdinetwork.asr.fixture.modalpha", "org.bdinetwork.asr.fixture.modbeta" };
        Set<String> fixturePair = Set.of(fixtureModules[0], fixtureModules[1]);

        Map<String, Set<String>> behaviorGraph = buildModuleGraph(fixture, fixtureModules, false);
        Map<String, Set<String>> dataGraph = buildModuleGraph(fixture, fixtureModules, true);

        assertThat(firstCycle(behaviorGraph)).as("behavior graph must detect the modalpha <-> modbeta cycle")
                .isNotNull();
        assertThat(firstCycle(dataGraph)).as("data graph carries no entity edges here, so it is acyclic").isNull();

        assertThatThrownBy(() -> assertAcyclic(behaviorGraph, "behavior", Map.of()))
                .as("an un-allow-listed cycle must still fail the build").isInstanceOf(AssertionError.class);
        assertAcyclic(behaviorGraph, "behavior", Map.of(fixturePair, "test-only: proves an allow-listed pair cycle "
                + "is tolerated"));
    }

    /// An allow-listed pair only excuses the direct round trip between its two modules, never a longer cycle that
    /// merely routes through one of that pair's edges: `participant -> onboarding -> attribute -> participant` shares
    /// its first edge with the allow-listed `participant <-> onboarding` pair, but the three-module cycle it forms is
    /// not itself allow-listed and must still be reported. Hand-built, not against this class's own
    /// [#ALLOWED_DATA_CYCLES], so the check's correctness never depends on which production cycles happen to exist that
    /// week — same reasoning as [#staleAllowListEntryIsReported]. Against the pruning implementation this ticket
    /// replaces, this cycle went unreported: excusing the direct round trip pruned both `participant <-> onboarding`
    /// edges from the working graph, which also removed the edge this longer cycle needed and left it invisible to
    /// the search.
    @Test
    void longerCycleThroughAllowListedPairEdgeIsRejected() {
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        graph.put("participant", new LinkedHashSet<>(Set.of("onboarding")));
        graph.put("onboarding", new LinkedHashSet<>(List.of("participant", "attribute")));
        graph.put("attribute", new LinkedHashSet<>(Set.of("participant")));

        Map<Set<String>, String> allowedCycles = Map
                .of(Set.of("participant", "onboarding"), "test-only: direct round trip stays tolerated");

        assertThatThrownBy(() -> assertAcyclic(graph, "data", allowedCycles)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("attribute");
    }

    /// The direct two-node round trip between an allow-listed pair stays tolerated: fixing
    /// [#longerCycleThroughAllowListedPairEdgeIsRejected] removes a hole that let a longer cycle hide behind the
    /// allow-list, it does not withdraw the ADR-00031 §2 / TDR-CORE-0053 exemption for the pair's own direct cycle.
    @Test
    void directAllowListedRoundTripStillTolerated() {
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        graph.put("participant", new LinkedHashSet<>(Set.of("onboarding")));
        graph.put("onboarding", new LinkedHashSet<>(Set.of("participant")));

        Map<Set<String>, String> allowedCycles = Map
                .of(Set.of("participant", "onboarding"), "test-only: direct round trip stays tolerated");

        assertAcyclic(graph, "data", allowedCycles);
    }

    /// An allow-list entry for a module pair the graph does not actually cycle through must be reported, not silently
    /// tolerated — proven on a hand-built graph (not this class's own [#ALLOWED_DATA_CYCLES]) so the check's correctness
    /// never depends on which production cycles happen to exist that week. `modX <-> modY` genuinely cycles and must not
    /// be reported; `modX <-> modZ` has only a one-directional edge (no cycle at all) and must be.
    @Test
    void staleAllowListEntryIsReported() {
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        graph.put("modX", new LinkedHashSet<>(Set.of("modY", "modZ")));
        graph.put("modY", new LinkedHashSet<>(Set.of("modX")));
        graph.put("modZ", new LinkedHashSet<>());

        Map<Set<String>, String> allowedCycles = Map.of( //
                Set.of("modX", "modY"), "genuine cycle: tolerated", //
                Set.of("modX", "modZ"), "stale: modX -> modZ has no return edge");

        assertThat(staleAllowListEntries(graph, allowedCycles)).containsExactly(Set.of("modX", "modZ"));
    }

    // --- Query-string guard: a module's own JPQL/HQL/native-query text is a String constant, invisible to every rule
    // above, all of which judge bytecode *dependencies*. A query string naming another module's entity by simple name
    // couples the modules exactly as a type reference would, but leaves no dependency edge at all.

    /// A double-quoted literal, as an unrolled loop with possessive quantifiers: each run of plain characters is one
    /// step, so matching does not recurse once per character the way `(?:[^"\\]|\\.)*` does.
    private static final Pattern STRING_LITERAL = Pattern.compile("\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"");

    /// Lower-cased substrings whose presence marks a literal as query-shaped, so an unrelated literal that happens to
    /// contain another module's entity name (a log message, an error string) is not judged at all.
    private static final List<String> QUERY_MARKERS = List.of("select ", " from ", "delete from ", " join ", " where ");

    /// The module list, per [#MODULES], as a package -> artifact source root.
    private static Path moduleSourceRoot(String module) {
        return ModuleFiles.at(SOURCE_ROOT).resolve(module.replace('.', '/'));
    }

    /// Every production `.java` file under `root`, recursively.
    private static List<Path> javaSourcesUnder(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(path -> path.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot walk " + root, e);
        }
    }

    private static String readSource(Path source) {
        try {
            return Files.readString(source);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + source, e);
        }
    }

    /// Every module's entity simple names (its `M.entity` package), derived the same way [#buildModuleGraph] derives
    /// the data graph, so the banned-name list can never drift from what [#inEntityZone] already treats as
    /// published data.
    private static Map<String, Set<String>> entitySimpleNamesByModule(JavaClasses productionClasses) {
        Map<String, Set<String>> byModule = new LinkedHashMap<>();
        for (String module : ENTITY_OWNERS) {
            byModule.put(module, new TreeSet<>());
        }
        for (JavaClass javaClass : productionClasses) {
            String owner = owningModule(javaClass.getPackageName(), ENTITY_OWNERS);
            if (owner != null && inEntityZone(javaClass.getPackageName(), owner)) {
                Objects.requireNonNull(byModule.get(owner), "byModule is pre-populated with every module")
                        .add(javaClass.getSimpleName());
            }
        }
        return byModule;
    }

    /// Splits `source` into its string literals, joining a chain of literals concatenated with a bare `+` into one
    /// logical string (query text is routinely built that way, and a name can straddle the concatenation boundary),
    /// unescaping `\"` back to `"` so the joined text reads as the runtime string would.
    private static List<String> logicalStringLiterals(String source) {
        Matcher matcher = STRING_LITERAL.matcher(source);
        List<String> contents = new ArrayList<>();
        List<int[]> spans = new ArrayList<>();
        while (matcher.find()) {
            String raw = matcher.group();
            contents.add(raw.substring(1, raw.length() - 1).replace("\\\"", "\""));
            spans.add(new int[] { matcher.start(), matcher.end() });
        }

        List<String> logical = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < contents.size(); i++) {
            current.append(contents.get(i));
            boolean concatenatesIntoNext = i + 1 < contents.size()
                    && source.substring(spans.get(i)[1], spans.get(i + 1)[0]).strip().equals("+");
            if (!concatenatesIntoNext) {
                logical.add(current.toString());
                current = new StringBuilder();
            }
        }
        return logical;
    }

    /// The violations in `source` (read from `sourceLabel`, used only for the failure message): every query-shaped
    /// logical literal that names one of `bannedEntityNames` as a whole word.
    private static List<String> queryStringViolations(
            String sourceLabel,
            String source,
            Set<String> bannedEntityNames) {
        List<String> violations = new ArrayList<>();
        for (String literal : logicalStringLiterals(source)) {
            String lower = literal.toLowerCase(Locale.ROOT);
            if (QUERY_MARKERS.stream().noneMatch(lower::contains)) {
                continue;
            }
            for (String entityName : bannedEntityNames) {
                if (Pattern.compile("\\b" + Pattern.quote(entityName) + "\\b").matcher(literal).find()) {
                    violations.add(sourceLabel + " names " + entityName + " in a query string: " + literal.strip());
                }
            }
        }
        return violations;
    }

    /// A module's own query strings must never name an entity owned by a different module: that couples the modules
    /// through a String constant, which [#onlySeamReachableAcrossModules] and the two cycle rules — every rule above
    /// this one — cannot see, because none of them inspect anything but bytecode dependencies. Proven by
    /// [#queryStringGuardFlagsOffendingLiteralAndSparesClean] before this rule is trusted to pass.
    @Test
    void queryStringsNameNoOtherModulesEntity() {
        JavaClasses production = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("org.bdinetwork");
        Map<String, Set<String>> entitiesByModule = entitySimpleNamesByModule(production);

        List<String> violations = new ArrayList<>();
        for (String module : MODULES) {
            Set<String> bannedEntityNames = new TreeSet<>();
            for (var entry : entitiesByModule.entrySet()) {
                if (!entry.getKey().equals(module)) {
                    bannedEntityNames.addAll(entry.getValue());
                }
            }
            if (bannedEntityNames.isEmpty()) {
                continue;
            }
            for (Path source : javaSourcesUnder(moduleSourceRoot(module))) {
                violations.addAll(queryStringViolations(module + ": " + source, readSource(source), bannedEntityNames));
            }
        }

        assertThat(violations).as(
                "A query string naming another module's entity by simple name is a string-hidden cross-module"
                        + " coupling: resolve the identifiers in the caller and pass them in instead of naming the"
                        + " owning entity in a JPQL/HQL/native-query string")
                .isEmpty();
    }

    /// The query-string guard must actually be able to fail: it flags [OffendingQueryStrings]'s literal, which names a
    /// foreign entity across a concatenation boundary exactly as the coupling this guard exists for did, and it spares
    /// [CleanQueryStrings]'s equally query-shaped, but not foreign-naming, literal.
    @Test
    void queryStringGuardFlagsOffendingLiteralAndSparesClean() {
        Set<String> bannedEntityNames = Set.of("FixtureOtherModuleEntity");
        Path offending = ModuleFiles
                .at("src/test/java/org/bdinetwork/asr/fixture/querystrings/OffendingQueryStrings.java");
        Path clean = ModuleFiles.at("src/test/java/org/bdinetwork/asr/fixture/querystrings/CleanQueryStrings.java");

        assertThat(queryStringViolations("offending fixture", readSource(offending), bannedEntityNames)).isNotEmpty();
        assertThat(queryStringViolations("clean fixture", readSource(clean), bannedEntityNames)).isEmpty();
    }

    /// The literal scanner must not recurse once per character: a long literal, such as an OpenAPI description, would
    /// otherwise overflow the default thread stack. The escaped quote checks that the scan still reads `\"` as part of
    /// the literal.
    @Test
    void literalScannerHandlesALongLiteral() {
        String body = "x".repeat(20_000) + "\\\"" + "y".repeat(20_000);
        String source = "String s = \"" + body + "\";";

        assertThat(logicalStringLiterals(source)).singleElement().asString().hasSize(40_001).contains("x\"y");
    }

}
