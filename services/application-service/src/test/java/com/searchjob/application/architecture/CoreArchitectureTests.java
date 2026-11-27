package com.searchjob.application.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.tools.ToolProvider;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CoreArchitectureTests {
    @TempDir Path output;

    @Test void domainAndApplicationCompileWithOnlyTheJdk() throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Run architecture tests with a JDK");
        var root = Path.of("src/main/java/com/searchjob/application");
        var arguments = new ArrayList<>(List.of("--release", "21", "-proc:none", "-classpath",
                output.toString(), "-d", output.toString(), "-encoding", "UTF-8"));
        for (String layer : List.of("domain", "application")) {
            try (var files = Files.walk(root.resolve(layer))) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(p -> arguments.add(p.toString()));
            }
        }
        assertEquals(0, compiler.run(null, null, null, arguments.toArray(String[]::new)),
                "Core must compile without Spring, JPA, transport libraries or adapters");
    }
}
