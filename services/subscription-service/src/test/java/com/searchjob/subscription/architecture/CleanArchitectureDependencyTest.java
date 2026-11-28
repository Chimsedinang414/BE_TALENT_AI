package com.searchjob.subscription.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CleanArchitectureDependencyTest {

    private static final List<String> FORBIDDEN_INFRA_PREFIXES = List.of(
            "org.springframework.",
            "jakarta.persistence.",
            "jakarta.servlet.",
            "com.fasterxml.jackson.",
            "io.swagger.",
            "io.jsonwebtoken.",
            "com.searchjob.subscription.adapter.",
            "com.searchjob.subscription.config.",
            "com.searchjob.subscription.dto.",
            "com.searchjob.subscription.entity.",
            "com.searchjob.subscription.repository.",
            "com.searchjob.subscription.security.",
            "com.searchjob.subscription.service.",
            "com.searchjob.subscription.exception."
    );

    @Test
    @DisplayName("domain must not depend on application or infrastructure")
    void domain_must_remain_independent() throws IOException {
        List<String> forbidden = new ArrayList<>(FORBIDDEN_INFRA_PREFIXES);
        forbidden.add("com.searchjob.subscription.application.");
        assertNoForbiddenImports("src/main/java/com/searchjob/subscription/domain", forbidden);
    }

    @Test
    @DisplayName("application must depend only on domain and application ports")
    void application_must_not_depend_on_infrastructure() throws IOException {
        assertNoForbiddenImports("src/main/java/com/searchjob/subscription/application",
                FORBIDDEN_INFRA_PREFIXES);
    }

    private void assertNoForbiddenImports(String root, List<String> forbiddenPrefixes) throws IOException {
        Path rootDir = Path.of(root);
        assertThat(Files.isDirectory(rootDir)).as("Directory should exist: %s", rootDir).isTrue();
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(rootDir)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (!line.startsWith("import ")) {
                        continue;
                    }
                    String imported = line.substring("import ".length())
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
        assertThat(violations).isEmpty();
    }
}
