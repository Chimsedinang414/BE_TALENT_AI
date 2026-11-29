package com.searchjob.profile.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the Clean Architecture Dependency Rule across {@code domain} and {@code application} layers.
 */
class CleanArchitectureDependencyTest {

    private static final List<String> FORBIDDEN_INFRA_PREFIXES = List.of(
            "org.springframework.",
            "org.bson.",
            "com.mongodb.",
            "com.cloudinary.",
            "jakarta.",
            "com.fasterxml.jackson.",
            "io.swagger.",
            "io.jsonwebtoken.",
            "com.searchjob.profile.adapter.",
            "com.searchjob.profile.config.",
            "com.searchjob.profile.security."
    );

    @Test
    @DisplayName("domain layer must not depend on application, adapters, Spring, MongoDB, Cloudinary, JJWT, or Web")
    void domain_layer_must_remain_pure() throws IOException {
        Path domainDir = Path.of("src/main/java/com/searchjob/profile/domain");
        List<String> violations = new ArrayList<>();

        List<String> forbiddenForDomain = new ArrayList<>(FORBIDDEN_INFRA_PREFIXES);
        forbiddenForDomain.add("com.searchjob.profile.application.");

        scanForbiddenImports(domainDir, forbiddenForDomain, violations);
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("application layer must not depend on adapters, config, security, Spring, MongoDB, Cloudinary, or Web")
    void application_layer_must_remain_framework_free() throws IOException {
        Path appDir = Path.of("src/main/java/com/searchjob/profile/application");
        List<String> violations = new ArrayList<>();

        scanForbiddenImports(appDir, FORBIDDEN_INFRA_PREFIXES, violations);
        assertThat(violations).isEmpty();
    }

    private void scanForbiddenImports(Path rootDir, List<String> forbiddenPrefixes, List<String> violations) throws IOException {
        assertThat(Files.isDirectory(rootDir)).as("Directory should exist: %s", rootDir).isTrue();
        try (Stream<Path> files = Files.walk(rootDir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    String trimmed = lines.get(i).trim();
                    if (!trimmed.startsWith("import ")) {
                        continue;
                    }
                    String imported = trimmed.substring("import ".length())
                            .replace("static ", "")
                            .replace(";", "")
                            .trim();
                    for (String prefix : forbiddenPrefixes) {
                        if (imported.startsWith(prefix)) {
                            violations.add(file + ":" + (i + 1) + " imports forbidden package " + imported);
                        }
                    }
                }
            }
        }
    }
}
