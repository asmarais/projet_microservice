package org.example.achat.infrastructure.config;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConfigServerApplicationTests {

    /**
     * The Git-backed repository is created inside the test so the suite does not
     * depend on the developer's nested config-repo checkout (CI has no .git there).
     */
    private static final Path CONFIG_REPOSITORY = createConfigRepository();

    @DynamicPropertySource
    static void configRepositoryProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.config.server.git.uri", () -> CONFIG_REPOSITORY.toUri().toString());
        registry.add("spring.cloud.config.server.git.default-label", () -> "main");
    }

    private static Path createConfigRepository() {
        try {
            Path repository = Files.createTempDirectory("config-server-test-repo");
            Files.writeString(repository.resolve("application.yml"), "safe-local-default: test\n");
            try (Git git = Git.init()
                    .setDirectory(repository.toFile())
                    .setInitialBranch("main")
                    .call()) {
                git.add().addFilepattern(".").call();
                git.commit()
                        .setMessage("Seed test configuration")
                        .setAuthor("config-server-test", "test@example.com")
                        .setCommitter("config-server-test", "test@example.com")
                        .call();
            }
            return repository;
        } catch (IOException | GitAPIException ex) {
            throw new IllegalStateException("Could not create the test configuration repository", ex);
        }
    }

    @Value("${local.server.port}")
    private int port;

    @Test
    void servesConfigurationFromLocalGitRepository() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/application/default"))
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("safe-local-default");
    }
}
