package com.searchjob.blog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.model.IndexOptions;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
    "jwt.secret=" + BlogApiTest.TEST_SECRET,
    "blog.cloudinary.cloud-name=",
    // The in-memory server does not implement the Actuator indicator's hello command.
    "management.health.mongo.enabled=false"
})
@AutoConfigureMockMvc
class BlogApiTest {
    static final String TEST_SECRET = "test-signing-key-for-blog-only-123!";
    private static final String ADMIN = "b8693ea2-3607-404d-9470-a64b8227ebd7";
    private static final String EDITOR = "c1f21ff5-3515-4ab3-a789-e2e680768a80";
    private static final String ADMIN_POSTS = "/api/v1/admin/blog/posts";
    private static final String PUBLIC_POSTS = "/api/v1/blog/posts";
    private static final MongoServer SERVER = new MongoServer(new MemoryBackend());
    private static final int MONGO_PORT = SERVER.bind().getPort();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired MongoTemplate mongo;
    @Autowired BlogStore store;

    @DynamicPropertySource
    static void mongoUri(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", () -> "mongodb://127.0.0.1:" + MONGO_PORT + "/blog_test");
    }

    @BeforeEach
    void reset() {
        mongo.getCollection("posts").deleteMany(new Document());
        mongo.getCollection("categories").deleteMany(new Document());
        mongo.getCollection("posts").createIndex(new Document("slug", 1), new IndexOptions().unique(true));
        mongo.getCollection("categories").createIndex(new Document("slug", 1), new IndexOptions().unique(true));
    }

    @AfterAll
    static void stopMongo() {
        SERVER.shutdownNow();
    }

    @Test
    void adminRoleComesFromSignedAccessToken() throws Exception {
        mvc.perform(get(ADMIN_POSTS).header("X-User-Roles", "ADMIN")).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN_POSTS).header(HttpHeaders.AUTHORIZATION,
                        token(ADMIN, "CANDIDATE", Instant.now().plusSeconds(300))))
                .andExpect(status().isForbidden());
        mvc.perform(get(ADMIN_POSTS).header(HttpHeaders.AUTHORIZATION,
                        token(ADMIN, "ROLE_ADMIN", Instant.now().minusSeconds(300))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("SESSION_EXPIRED"));
        mvc.perform(get(PUBLIC_POSTS)).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));
        mvc.perform(get("/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("blog-service"));
        mvc.perform(head("/health")).andExpect(status().isOk());
        mvc.perform(head("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void publishesEditsHidesAndRepublishesWhileKeepingSlugAndHistory() throws Exception {
        JsonNode draft = createPost(Map.of("title", "Đánh giá hồ sơ", "contentMarkdown", "## First"));
        String path = ADMIN_POSTS + "/" + draft.get("id").asText();
        String slug = draft.get("slug").asText();
        String publicPath = PUBLIC_POSTS + "/" + slug;
        assertThat(slug).isEqualTo("danh-gia-ho-so");
        mvc.perform(get(publicPath)).andExpect(status().isNotFound());

        JsonNode published = read(mvc.perform(admin(post(path + "/publish"), ADMIN, Map.of("version", 0)))
                .andExpect(status().isOk()).andReturn());
        assertThat(published.get("firstPublishedAt").asText()).isNotBlank();
        mvc.perform(get(publicPath)).andExpect(status().isOk())
                .andExpect(jsonPath("$.contentHtml").value("<h2>First</h2>\n"))
                .andExpect(jsonPath("$.contentMarkdown").doesNotExist())
                .andExpect(jsonPath("$.history").doesNotExist());

        mvc.perform(admin(patch(path), EDITOR, Map.of("version", 1, "title", "New title",
                        "contentMarkdown", "**Edited**")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.updatedBy").value(EDITOR));
        mvc.perform(get(publicPath)).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New title"))
                .andExpect(jsonPath("$.contentHtml").value("<p><strong>Edited</strong></p>\n"));
        mvc.perform(admin(patch(path), ADMIN, Map.of("version", 2, "slug", "new-slug")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SLUG_LOCKED"));
        mvc.perform(admin(post(path + "/hide"), ADMIN, Map.of("version", 1)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        mvc.perform(admin(post(path + "/hide"), EDITOR, Map.of("version", 2))).andExpect(status().isOk());
        mvc.perform(get(publicPath)).andExpect(status().isNotFound());
        mvc.perform(get(PUBLIC_POSTS)).andExpect(jsonPath("$.meta.totalItems").value(0));
        mvc.perform(admin(post(path + "/publish"), ADMIN, Map.of("version", 3)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.firstPublishedAt").value(
                        published.get("firstPublishedAt").asText()))
                .andExpect(jsonPath("$.history.length()").value(5))
                .andExpect(jsonPath("$.history[3].actorId").value(EDITOR));
    }

    @Test
    void filtersAndPaginatesPublishedPostsAndAllowsClearingACategory() throws Exception {
        JsonNode category = read(mvc.perform(admin(post("/api/v1/admin/blog/categories"), ADMIN,
                Map.of("name", "Kỹ năng"))).andExpect(status().isCreated()).andReturn());
        String categoryId = category.get("id").asText();
        JsonNode first = createPost(Map.of("title", "Same title", "contentMarkdown", "First",
                "categoryId", categoryId));
        JsonNode second = createPost(Map.of("title", "Same title", "contentMarkdown", "Second"));
        assertThat(second.get("slug").asText()).isEqualTo("same-title-2");
        mvc.perform(admin(post(ADMIN_POSTS), ADMIN, Map.of("title", "Manual", "slug", "same-title")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SLUG_ALREADY_EXISTS"));

        String firstPath = ADMIN_POSTS + "/" + first.get("id").asText();
        String secondPath = ADMIN_POSTS + "/" + second.get("id").asText();
        mvc.perform(admin(post(firstPath + "/publish"), ADMIN, Map.of("version", 0))).andExpect(status().isOk());
        mvc.perform(admin(post(secondPath + "/publish"), ADMIN, Map.of("version", 0))).andExpect(status().isOk());
        mvc.perform(get(PUBLIC_POSTS).param("pageSize", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.meta.totalItems").value(2));
        mvc.perform(get(PUBLIC_POSTS).param("category", "ky-nang")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(first.get("id").asText()))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(admin(patch(firstPath), ADMIN, mapper.createObjectNode().put("version", 1).putNull("categoryId")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categoryId").doesNotExist());
        mvc.perform(get(PUBLIC_POSTS).param("category", "ky-nang"))
                .andExpect(jsonPath("$.meta.totalItems").value(0));
        mvc.perform(get(PUBLIC_POSTS).param("page", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void usesAnOptimisticDatabaseWrite() throws Exception {
        String id = createPost(Map.of("title", "Concurrent changes")).get("id").asText();
        var first = store.post(id);
        var stale = store.post(id);
        first.title = "Winning edit";
        store.save(first);
        stale.title = "Stale edit";
        assertThatThrownBy(() -> store.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(store.post(id).title).isEqualTo("Winning edit");
    }

    @Test
    void validatesMarkdownAndUploadedImageContent() throws Exception {
        JsonNode draft = createPost(Map.of("title", "Example", "contentMarkdown",
                "<script>alert(1)</script>\n\n[link](javascript:alert%281%29)\n\n"
                        + "![plain](http://example.com/a.png) ![safe](https://example.com/a.png)"));
        assertThat(draft.get("contentHtml").asText()).contains("&lt;script&gt;", "https://example.com/a.png")
                .doesNotContain("<script>", "javascript:", "http://example.com/a.png");
        mvc.perform(multipart("/api/v1/admin/blog/media")
                        .file(new MockMultipartFile("file", "fake.png", "image/png", new byte[] {1, 2, 3}))
                        .header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a0ScAAAAASUVORK5CYII=");
        mvc.perform(multipart("/api/v1/admin/blog/media")
                        .file(new MockMultipartFile("file", "cover.png", "image/png", png))
                        .header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error.code").value("MEDIA_UNAVAILABLE"));
    }

    @Test
    void documentsAllBlogOperationsAndAdminAuthentication() throws Exception {
        JsonNode swagger = read(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn());
        var operations = new HashSet<String>();
        swagger.get("paths").properties().forEach(path -> path.getValue().properties().forEach(method -> {
            var operation = method.getValue();
            if (operation.has("operationId")) {
                operations.add(operation.get("operationId").asText());
                assertThat(operation.has("security")).isEqualTo(path.getKey().startsWith("/api/v1/admin/"));
            }
        }));
        assertThat(operations).containsExactlyInAnyOrder("listPublishedPosts", "getPublishedPost",
                "listBlogCategories", "listAdminBlogPosts", "createBlogPost", "getAdminBlogPost", "updateBlogPost",
                "publishBlogPost", "hideBlogPost", "listAdminBlogCategories", "createBlogCategory",
                "updateBlogCategory", "uploadBlogCover");
    }

    private JsonNode createPost(Map<String, String> input) throws Exception {
        return read(mvc.perform(admin(post(ADMIN_POSTS), ADMIN, input)).andExpect(status().isCreated()).andReturn());
    }

    private JsonNode read(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request, String actor, Object body)
            throws Exception {
        return request.header(HttpHeaders.AUTHORIZATION, token(actor, "ROLE_ADMIN", Instant.now().plusSeconds(300)))
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
    }

    private static String token(String subject, String role, Instant expires) {
        return "Bearer " + Jwts.builder().subject(subject).expiration(Date.from(expires))
                .claim("roles", List.of(role))
                .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
