package com.klu.attendance.co6;

import com.klu.attendance.bootstrap.CompositionRoot;
import com.klu.attendance.payroll.domain.OvertimePolicy;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.observability.HealthRegistry;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO6 Verification Suite: Bounded Context Isolation Rules (Architecture Tests),
 * Forbidden Construct Checks (no Serializable, no parallelStream, no floating-point money),
 * and Observability / Degraded Mode Behaviour.
 */
class Co6ArchitectureAndObservabilityTest {

    private static final Pattern IMPORT_PATTERN = Pattern.compile("^\\s*import\\s+(?:static\\s+)?([a-zA-Z0-9_.]+);");
    private static final Set<String> BOUNDED_CONTEXTS = Set.of(
            "workforce", "attendance", "compliance", "payroll", "spatial", "vision");

    @Test
    void moduleBoundariesAndDependencyInversionHoldAcrossAllSources() throws IOException {
        Path srcRoot = Path.of("src", "main", "java", "com", "klu", "attendance");
        assertTrue(Files.exists(srcRoot));

        List<String> violations = new ArrayList<>();
        try (var walk = Files.walk(srcRoot)) {
            List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty());

            for (Path file : javaFiles) {
                String rel = srcRoot.relativize(file).toString().replace('\\', '/');
                String currentContext = rel.contains("/") ? rel.substring(0, rel.indexOf('/')) : "";
                String content = Files.readString(file, StandardCharsets.UTF_8);

                if (content.contains("java.io.Serializable") || content.contains("implements Serializable")) {
                    violations.add(rel + ": forbidden java.io.Serializable usage (CO5 Annex C.2)");
                }
                if (content.contains(".parallelStream()")) {
                    violations.add(rel + ": forbidden parallelStream() usage (CO3 Annex C.1)");
                }

                for (String line : content.split("\\R")) {
                    Matcher m = IMPORT_PATTERN.matcher(line);
                    if (!m.find()) continue;
                    String imp = m.group(1);
                    if (!imp.startsWith("com.klu.attendance.")) continue;

                    String rest = imp.substring("com.klu.attendance.".length());
                    String importedContext = rest.contains(".") ? rest.substring(0, rest.indexOf('.')) : rest;

                    // Rule 1: shared kernel must never depend on any bounded context or bootstrap
                    if ("shared".equals(currentContext) && !"shared".equals(importedContext)) {
                        violations.add(rel + ": shared kernel depends on " + imp);
                    }
                    // Rule 2: Bounded contexts must never import each other directly (only bootstrap wires ports)
                    if (BOUNDED_CONTEXTS.contains(currentContext)
                            && BOUNDED_CONTEXTS.contains(importedContext)
                            && !currentContext.equals(importedContext)) {
                        violations.add(rel + ": cross-context coupling to " + imp);
                    }
                    // Rule 3: Domain layer must never depend on infrastructure layer
                    if (rel.contains("/domain/") && imp.contains(".infrastructure.")) {
                        violations.add(rel + ": domain depends inward violation -> " + imp);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "Architecture boundary violations detected:\n" + String.join("\n", violations));
    }

    @Test
    void moneyAndOvertimeContainZeroFloatingPointFieldsOrParameters() {
        for (Class<?> cls : List.of(Money.class, OvertimePolicy.class)) {
            for (var field : cls.getDeclaredFields()) {
                assertNotEquals(double.class, field.getType(), cls.getSimpleName() + " uses double");
                assertNotEquals(float.class, field.getType(), cls.getSimpleName() + " uses float");
            }
            for (var method : cls.getDeclaredMethods()) {
                assertNotEquals(double.class, method.getReturnType());
                assertNotEquals(float.class, method.getReturnType());
                for (var pt : method.getParameterTypes()) {
                    assertNotEquals(double.class, pt);
                    assertNotEquals(float.class, pt);
                }
            }
        }
    }

    @Test
    void degradedModeReflectedInHealthChecksWhenCircuitOpens() {
        try (CompositionRoot root = CompositionRoot.createDefault(false)) {
            assertEquals(HealthRegistry.Status.UP, root.health.aggregateStatus());

            // Trip circuit breaker into OPEN state
            for (int i = 0; i < 5; i++) {
                root.ingestionBreaker.recordTransientFailure();
            }
            assertEquals(HealthRegistry.Status.DEGRADED, root.health.aggregateStatus());
            assertEquals(HealthRegistry.Status.DEGRADED,
                    root.health.evaluateAll().get("attendance_circuit_breaker").status());
        }
    }
}
