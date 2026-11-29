package com.searchjob.company;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CoreArchitectureTests {
    @TempDir Path output;

    @Test
    void domainAndApplicationCompileWithOnlyTheJdk() throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Run architecture tests with a JDK");
        var base = Path.of("src/main/java/com/searchjob/company");
        for (var layer : List.of("domain", "application")) {
            var arguments = new ArrayList<>(List.of("--release", "21", "-proc:none",
                    "-classpath", output.toString(), "-d", output.toString()));
            try (var files = Files.walk(base.resolve(layer))) {
                files.filter(p -> p.toString().endsWith(".java"))
                        .forEach(p -> arguments.add(p.toString()));
            }
            var diagnostics = new ByteArrayOutputStream();
            assertEquals(0, compiler.run(null, diagnostics, diagnostics, arguments.toArray(String[]::new)),
                    diagnostics::toString);
        }
    }
}
