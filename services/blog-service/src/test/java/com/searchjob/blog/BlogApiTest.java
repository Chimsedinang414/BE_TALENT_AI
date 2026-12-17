package com.searchjob.blog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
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
import com.searchjob.blog.integration.cloudinary.CloudinaryCoverStorage;
import com.searchjob.blog.integration.cloudinary.CloudinaryCoverStorage.UploadedCover;
import com.searchjob.blog.repository.BlogRepository;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
    private static final String ADMIN_CATEGORIES = "/api/v1/admin/blog/categories";
    private static final String ADMIN_MEDIA = "/api/v1/admin/blog/media";
    private static final String COVER_URL = "https://example.com/cover.png";
    private static final String LEGACY_TYPE_PREFIX = "com.searchjob.blog.BlogDocuments$";
    private static final MongoServer SERVER = new MongoServer(new MemoryBackend());
    private static final int MONGO_PORT = SERVER.bind().getPort();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired MongoTemplate mongo;
    @Autowired BlogRepository repository;
    @MockitoSpyBean CloudinaryCoverStorage cloudinary;

    @DynamicPropertySource
    static void mongoUri(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", () -> "mongodb://127.0.0.1:" + MONGO_PORT + "/blog_test");
    }

    @BeforeEach
    void reset() {
        mongo.getCollection("posts").deleteMany(new Document());
        mongo.getCollection("categories").deleteMany(new Document());
        mongo.getCollection("media_assets").deleteMany(new Document());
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
        JsonNode category = read(mvc.perform(admin(post(ADMIN_CATEGORIES), ADMIN,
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
    void patchKeepsOmittedReferencesAndClearsExplicitNullReferences() throws Exception {
        String categoryId = read(mvc.perform(admin(post(ADMIN_CATEGORIES), ADMIN, Map.of("name", "Updates")))
                .andExpect(status().isCreated()).andReturn()).get("id").asText();
        String coverId = "cover";
        insertLegacyMedia(coverId, Date.from(Instant.now()));
        JsonNode draft = createPost(Map.of("title", "Original title", "categoryId", categoryId, "coverImageId", coverId));
        String path = ADMIN_POSTS + "/" + draft.get("id").asText();

        mvc.perform(admin(patch(path), ADMIN, Map.of("version", 0, "title", "Edited title")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categoryId").value(categoryId))
                .andExpect(jsonPath("$.coverImageId").value(coverId));
        mvc.perform(admin(patch(path), ADMIN, mapper.createObjectNode().put("version", 1).putNull("title")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(admin(patch(path), ADMIN,
                        mapper.createObjectNode().put("version", 1).putNull("categoryId").putNull("coverImageId")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Edited title"))
                .andExpect(jsonPath("$.categoryId").doesNotExist()).andExpect(jsonPath("$.category").doesNotExist())
                .andExpect(jsonPath("$.coverImageId").doesNotExist()).andExpect(jsonPath("$.coverImage").doesNotExist());
    }

    @Test
    void readsAndUpdatesDocumentsWithLegacyMongoTypeTags() throws Exception {
        Date createdAt = Date.from(Instant.parse("2026-01-01T00:00:00Z"));
        String postId = "legacy-post";
        String categoryId = "legacy-category";
        String coverId = "legacy-cover";
        mongo.getCollection("categories").insertOne(new Document("_id", categoryId)
                .append("_class", LEGACY_TYPE_PREFIX + "Category").append("name", "Legacy category")
                .append("slug", categoryId).append("version", 0L).append("createdBy", ADMIN)
                .append("updatedBy", ADMIN).append("createdAt", createdAt).append("updatedAt", createdAt));
        insertLegacyMedia(coverId, createdAt);
        var created = new Document("action", "CREATED").append("actorId", ADMIN).append("occurredAt", createdAt)
                .append("version", 0L).append("toStatus", "DRAFT");
        mongo.getCollection("posts").insertOne(new Document("_id", postId)
                .append("_class", LEGACY_TYPE_PREFIX + "Post").append("title", "Legacy post").append("slug", postId)
                .append("status", "DRAFT").append("contentMarkdown", "Legacy content")
                .append("contentHtml", "<p>Legacy content</p>\n").append("categoryId", categoryId)
                .append("coverImageId", coverId).append("version", 0L).append("history", List.of(created))
                .append("createdBy", ADMIN).append("updatedBy", ADMIN)
                .append("createdAt", createdAt).append("updatedAt", createdAt));

        String path = ADMIN_POSTS + "/" + postId;
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.category.id").value(categoryId))
                .andExpect(jsonPath("$.coverImage.url").value(COVER_URL))
                .andExpect(jsonPath("$.history[0].action").value("CREATED"));
        mvc.perform(admin(patch(path), EDITOR, Map.of("version", 0, "title", "Edited legacy post")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.history[1].actorId").value(EDITOR))
                .andExpect(jsonPath("$.history[1].version").value(1));
        mvc.perform(admin(patch(ADMIN_CATEGORIES + "/" + categoryId), EDITOR,
                        Map.of("version", 0, "name", "Edited legacy category")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        Document saved = mongo.getCollection("posts").find(new Document("_id", postId)).first();
        assertThat(saved).containsEntry("_class", LEGACY_TYPE_PREFIX + "Post").containsEntry("version", 1L)
                .containsEntry("categoryId", categoryId).containsEntry("coverImageId", coverId);
        assertThat(saved.getList("history", Document.class)).hasSize(2).first().isEqualTo(created);
        assertThat(mongo.getCollection("categories").find(new Document("_id", categoryId)).first())
                .containsEntry("_class", LEGACY_TYPE_PREFIX + "Category").containsEntry("version", 1L);
    }

    @Test
    void usesAnOptimisticDatabaseWrite() throws Exception {
        String id = createPost(Map.of("title", "Concurrent changes")).get("id").asText();
        var first = repository.post(id);
        var stale = repository.post(id);
        first.setTitle("Winning edit");
        repository.save(first);
        stale.setTitle("Stale edit");
        assertThatThrownBy(() -> repository.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(repository.post(id).getTitle()).isEqualTo("Winning edit");
    }

    @Test
    void validatesMarkdownAndUploadedImageContent() throws Exception {
        JsonNode draft = createPost(Map.of("title", "Example", "contentMarkdown",
                "<script>alert(1)</script>\n\n[link](javascript:alert%281%29)\n\n"
                        + "![plain](http://example.com/a.png) ![safe](https://example.com/a.png)"));
        assertThat(draft.get("contentHtml").asText()).contains("&lt;script&gt;", "https://example.com/a.png")
                .doesNotContain("<script>", "javascript:", "http://example.com/a.png");
        mvc.perform(multipart(ADMIN_MEDIA)
                        .file(new MockMultipartFile("file", "fake.png", "image/png", new byte[] {1, 2, 3}))
                        .header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(multipart(ADMIN_MEDIA)
                        .file(new MockMultipartFile("file", "cover.png", "image/png", png()))
                        .header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error.code").value("MEDIA_UNAVAILABLE"));
    }

    @Test
    void uploadsCoverAndPersistsCloudinaryMetadata() throws Exception {
        byte[] png = png();
        String publicId = "covers/uploaded-cover";
        doReturn(new UploadedCover(publicId, COVER_URL, 1, 1))
                .when(cloudinary).upload(aryEq(png), eq("png"), anyString());

        JsonNode cover = read(mvc.perform(multipart(ADMIN_MEDIA)
                        .file(new MockMultipartFile("file", "cover.png", "image/png", png))
                        .header(HttpHeaders.AUTHORIZATION, token(ADMIN, "ADMIN", Instant.now().plusSeconds(300))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.url").value(COVER_URL))
                .andExpect(jsonPath("$.width").value(1)).andExpect(jsonPath("$.height").value(1)).andReturn());
        String id = cover.get("id").asText();
        assertThat(mongo.getCollection("media_assets").find(new Document("_id", id)).first())
                .containsEntry("_class", LEGACY_TYPE_PREFIX + "Media").containsEntry("cloudinaryPublicId", publicId)
                .containsEntry("secureUrl", COVER_URL).containsEntry("format", "png").containsEntry("uploadedBy", ADMIN);
        assertThat(createPost(Map.of("title", "With a cover", "coverImageId", id)).at("/coverImage/id").asText())
                .isEqualTo(id);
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

    private void insertLegacyMedia(String id, Date createdAt) {
        mongo.getCollection("media_assets").insertOne(new Document("_id", id)
                .append("_class", LEGACY_TYPE_PREFIX + "Media").append("cloudinaryPublicId", "covers/" + id)
                .append("secureUrl", COVER_URL).append("format", "png").append("width", 1).append("height", 1)
                .append("uploadedBy", ADMIN).append("createdAt", createdAt));
    }

    private static byte[] png() {
        return Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a0ScAAAAASUVORK5CYII=");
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
