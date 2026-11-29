package com.searchjob.jobpostingservice;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

class CleanArchitectureTests {
    private static final Path ROOT = Path.of("src/main/java/com/searchjob/jobpostingservice");

    @Test void coreDoesNotDependOnTransportPersistenceOrSpring() throws Exception {
        var forbidden = Pattern.compile("(?:org\\.springframework|jakarta\\.|io\\.grpc|com\\.google\\.protobuf|"
                + "com\\.searchjob\\.jobpostingservice\\.(?:infrastructure|presentation))");
        for (String layer : new String[]{"domain", "application"}) {
            try (var paths = Files.walk(ROOT.resolve(layer))) {
                for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                    assertFalse(forbidden.matcher(Files.readString(path)).find(), () -> "Outer dependency in " + path);
                }
            }
        }
    }

    @Test void domainDoesNotDependOnApplication() throws Exception {
        try (var paths = Files.walk(ROOT.resolve("domain"))) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertFalse(Files.readString(path).contains("com.searchjob.jobpostingservice.application"),
                        () -> "Application dependency in " + path);
            }
        }
    }
}
