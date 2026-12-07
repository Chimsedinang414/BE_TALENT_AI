package com.searchjob.application.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.tools.ToolProvider;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CoreArchitectureTests {
    @TempDir Path output;

    @Test void entitiesCompileWithoutUseCasesOrFrameworks() throws Exception {
        compileLayers(List.of("domain"));
    }

    @Test void domainAndUseCasesCompileWithOnlyTheJdk() throws Exception {
        compileLayers(List.of("domain", "usecase"));
    }

    @Test void interfaceAdaptersDoNotDependOnInfrastructure() throws Exception {
        var root = Path.of("src/main/java/com/searchjob/application/interfaceadapter");
        try (var files = Files.walk(root)) {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertFalse(Files.readString(file).contains("com.searchjob.application.infrastructure."),
                        file + " must depend inward through use-case boundaries");
            }
        }
    }

    @Test void queryWorkflowsCannotLoadWriteAggregatesOrUseCommandPersistence() throws Exception {
        var root = Path.of("src/main/java/com/searchjob/application/usecase/interactor");
        for (String name : List.of("ListCandidateApplicationsInteractor", "ListRecruiterApplicationsInteractor",
                "GetApplicationDetailInteractor", "GetApplicationHistoryInteractor", "DownloadApplicationResumeInteractor",
                "GetApplicationMatchInputInteractor", "GetRecruiterSummaryInteractor", "GetRecruiterApplicationTrendsInteractor", "ApplicationAccessPolicy")) {
            String source = Files.readString(root.resolve(name + ".java"));
            assertFalse(source.contains("ApplicationCommandStore"), name + " must use the read-side port");
            assertFalse(source.contains("JobApplication"), name + " must not hydrate write aggregates");
        }
    }

    private void compileLayers(List<String> layers) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Run architecture tests with a JDK");
        var root = Path.of("src/main/java/com/searchjob/application");
        var arguments = new ArrayList<>(List.of("--release", "21", "-proc:none", "-classpath",
                output.toString(), "-d", output.toString(), "-encoding", "UTF-8"));
        for (String layer : layers) {
            try (var files = Files.walk(root.resolve(layer))) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(p -> arguments.add(p.toString()));
            }
        }
        assertEquals(0, compiler.run(null, null, null, arguments.toArray(String[]::new)),
                "Core must compile without Spring, JPA, transport libraries or adapters");
    }
}
