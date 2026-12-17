package com.searchjob.blog.service;

import static com.searchjob.blog.model.Status.PUBLISHED;

import com.searchjob.blog.document.BlogDocuments.Category;
import com.searchjob.blog.document.BlogDocuments.Media;
import com.searchjob.blog.document.BlogDocuments.Post;
import com.searchjob.blog.exception.BlogException;
import com.searchjob.blog.model.Action;
import com.searchjob.blog.model.Revision;
import com.searchjob.blog.model.Status;
import com.searchjob.blog.repository.BlogRepository;
import com.searchjob.blog.service.dto.BlogViews.AdminCategory;
import com.searchjob.blog.service.dto.BlogViews.AdminPost;
import com.searchjob.blog.service.dto.BlogViews.AdminPostDetail;
import com.searchjob.blog.service.dto.BlogViews.CategoryView;
import com.searchjob.blog.service.dto.BlogViews.CoverImage;
import com.searchjob.blog.service.dto.BlogViews.PageView;
import com.searchjob.blog.service.dto.BlogViews.Pagination;
import com.searchjob.blog.service.dto.BlogViews.PublicPost;
import com.searchjob.blog.service.dto.BlogViews.PublicPostDetail;
import com.searchjob.blog.service.dto.PostCommands;
import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class BlogService {
    public static final int SLUG_LIMIT = 160;

    private final BlogRepository repository;
    private final BlogMarkdown markdown;

    BlogService(BlogRepository repository, BlogMarkdown markdown) {
        this.repository = repository;
        this.markdown = markdown;
    }

    public PageView<PublicPost> publishedPosts(int page, int size, String categorySlug) {
        Category category = categorySlug == null ? null : repository.categoryBySlug(categorySlug);
        if (categorySlug != null && category == null) {
            return new PageView<>(List.of(), new Pagination(page, size, 0, 0));
        }
        var posts = repository.publishedPosts(category == null ? null : category.getId(), page, size);
        var references = references(posts.getContent());
        return PageView.from(posts.map(post -> new PublicPost(post.getId(), post.getTitle(), post.getSlug(),
                post.getExcerpt(), references.cover(post), references.category(post), post.getFirstPublishedAt())));
    }

    public PublicPostDetail publishedPost(String slug) {
        Post post = repository.publishedPost(slug);
        if (post == null) {
            throw BlogException.notFound("Blog post not found.");
        }
        var references = references(List.of(post));
        return new PublicPostDetail(post.getId(), post.getTitle(), post.getSlug(), post.getExcerpt(),
                references.cover(post), references.category(post), post.getFirstPublishedAt(), post.getContentHtml());
    }

    public PageView<AdminPost> adminPosts(int page, int size, Status status) {
        var posts = repository.adminPosts(status, page, size);
        var references = references(posts.getContent());
        return PageView.from(posts.map(post -> new AdminPost(post.getId(), post.getTitle(), post.getSlug(),
                post.getExcerpt(), references.cover(post), references.category(post), post.getStatus(),
                post.getVersion(), post.getFirstPublishedAt(), post.getUpdatedAt())));
    }

    public AdminPostDetail adminPost(String id) {
        return adminDetail(requirePost(id));
    }

    public AdminPostDetail createPost(PostCommands.Create input, String actor) {
        validateReferences(input.categoryId(), input.coverImageId());
        Post post = new Post();
        post.setId(UUID.randomUUID().toString());
        post.setTitle(input.title().strip());
        post.setExcerpt(input.excerpt());
        setMarkdown(post, input.contentMarkdown() == null ? "" : input.contentMarkdown());
        post.setCategoryId(input.categoryId());
        post.setCoverImageId(input.coverImageId());
        post.setStatus(Status.DRAFT);
        post.setCreatedBy(actor);
        post.setCreatedAt(now());
        record(post, Action.CREATED, actor, null, 0);
        Post created = withSlug(input.slug(), post.getTitle(), "post", slug -> {
            post.setSlug(slug);
            return repository.insert(post);
        });
        return adminDetail(created);
    }

    public AdminPostDetail updatePost(String id, PostCommands.Update input, String actor) {
        Post post = requirePost(id);
        requireVersion(post.getVersion(), input.version());
        if (input.slug() != null && !input.slug().equals(post.getSlug())) {
            if (post.getFirstPublishedAt() != null) {
                throw BlogException.conflict("SLUG_LOCKED", "The slug is fixed after first publication.");
            }
            post.setSlug(input.slug());
        }
        if (input.title() != null) {
            if (input.title().isBlank()) {
                throw BlogException.invalid("The title must not be blank.");
            }
            post.setTitle(input.title().strip());
        }
        if (input.excerpt() != null) {
            post.setExcerpt(input.excerpt());
        }
        if (input.contentMarkdown() != null) {
            if (post.getStatus() == PUBLISHED && input.contentMarkdown().isBlank()) {
                throw BlogException.invalid("Published posts require content.");
            }
            setMarkdown(post, input.contentMarkdown());
        }
        validateReferences(input.categoryId(), input.coverImageId());
        if (input.categoryProvided()) {
            post.setCategoryId(input.categoryId());
        }
        if (input.coverProvided()) {
            post.setCoverImageId(input.coverImageId());
        }
        record(post, Action.UPDATED, actor, post.getStatus(), post.getVersion() + 1);
        try {
            return adminDetail(repository.save(post));
        } catch (DuplicateKeyException duplicate) {
            throw slugConflict();
        }
    }

    public AdminPostDetail publish(String id, long version, String actor) {
        Post post = requirePost(id);
        requireVersion(post.getVersion(), version);
        if (post.getStatus() == PUBLISHED) {
            throw BlogException.conflict("INVALID_POST_STATUS", "The post is already published.");
        }
        if (post.getContentMarkdown().isBlank()) {
            throw BlogException.invalid("Post content is required before publishing.");
        }
        Status before = post.getStatus();
        post.setStatus(PUBLISHED);
        record(post, Action.PUBLISHED, actor, before, post.getVersion() + 1);
        if (post.getFirstPublishedAt() == null) {
            post.setFirstPublishedAt(post.getUpdatedAt());
        }
        return adminDetail(repository.save(post));
    }

    public AdminPostDetail hide(String id, long version, String actor) {
        Post post = requirePost(id);
        requireVersion(post.getVersion(), version);
        if (post.getStatus() != PUBLISHED) {
            throw BlogException.conflict("INVALID_POST_STATUS", "Only published posts can be hidden.");
        }
        post.setStatus(Status.HIDDEN);
        record(post, Action.HIDDEN, actor, PUBLISHED, post.getVersion() + 1);
        return adminDetail(repository.save(post));
    }

    public List<CategoryView> publicCategories() {
        return repository.categories().stream().map(BlogService::categoryView).toList();
    }

    public List<AdminCategory> adminCategories() {
        return repository.categories().stream().map(BlogService::adminCategory).toList();
    }

    public AdminCategory createCategory(String name, String actor) {
        Category category = new Category();
        category.setId(UUID.randomUUID().toString());
        category.setName(name.strip());
        category.setCreatedBy(actor);
        category.setUpdatedBy(actor);
        category.setCreatedAt(now());
        category.setUpdatedAt(category.getCreatedAt());
        return adminCategory(withSlug(null, category.getName(), "category", slug -> {
            category.setSlug(slug);
            return repository.insert(category);
        }));
    }

    public AdminCategory updateCategory(String id, long version, String name, String actor) {
        Category category = repository.category(id);
        if (category == null) {
            throw BlogException.notFound("Blog category not found.");
        }
        requireVersion(category.getVersion(), version);
        category.setName(name.strip());
        category.setUpdatedBy(actor);
        category.setUpdatedAt(now());
        return adminCategory(repository.save(category));
    }

    private Post requirePost(String id) {
        Post post = repository.post(id);
        if (post == null) {
            throw BlogException.notFound("Blog post not found.");
        }
        return post;
    }

    private void validateReferences(String categoryId, String coverImageId) {
        if (categoryId != null && repository.category(categoryId) == null) {
            throw BlogException.invalid("The category does not exist.");
        }
        if (coverImageId != null && repository.media(coverImageId) == null) {
            throw BlogException.invalid("The cover image does not exist.");
        }
    }

    private void setMarkdown(Post post, String content) {
        post.setContentMarkdown(content);
        post.setContentHtml(markdown.render(content));
    }

    private static void record(Post post, Action action, String actor, Status before, long version) {
        post.setUpdatedAt(action == Action.CREATED ? post.getCreatedAt() : now());
        post.setUpdatedBy(actor);
        post.getHistory().add(new Revision(action, actor, post.getUpdatedAt(), version, before, post.getStatus()));
    }

    private static void requireVersion(long current, long expected) {
        if (current != expected) {
            throw BlogException.conflict("VERSION_CONFLICT", "Reload the resource and retry.");
        }
    }

    private static <T> T withSlug(String explicit, String title, String fallback, Function<String, T> insert) {
        String base = explicit != null ? explicit : slugify(title, fallback);
        for (long sequence = 1; ; sequence++) {
            String suffix = sequence == 1 ? "" : "-" + sequence;
            String slug = trimSlug(base, SLUG_LIMIT - suffix.length()) + suffix;
            try {
                return insert.apply(slug);
            } catch (DuplicateKeyException duplicate) {
                if (explicit != null) {
                    throw slugConflict();
                }
            }
        }
    }

    private static String slugify(String title, String fallback) {
        String normalized = Normalizer.normalize(title.toLowerCase(Locale.ROOT).replace('đ', 'd'),
                        Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceFirst("^-+", "");
        String slug = trimSlug(normalized, SLUG_LIMIT);
        return slug.isEmpty() ? fallback : slug;
    }

    private static String trimSlug(String slug, int limit) {
        return slug.substring(0, Math.min(slug.length(), limit)).replaceFirst("-+$", "");
    }

    private static BlogException slugConflict() {
        return BlogException.conflict("SLUG_ALREADY_EXISTS", "This slug is already in use.");
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private AdminPostDetail adminDetail(Post post) {
        var references = references(List.of(post));
        return new AdminPostDetail(post.getId(), post.getTitle(), post.getSlug(), post.getExcerpt(),
                post.getContentMarkdown(), post.getContentHtml(), post.getCoverImageId(), references.cover(post),
                post.getCategoryId(), references.category(post), post.getStatus(), post.getVersion(),
                post.getFirstPublishedAt(), post.getCreatedBy(), post.getCreatedAt(), post.getUpdatedBy(),
                post.getUpdatedAt(), List.copyOf(post.getHistory()));
    }

    private References references(List<Post> posts) {
        var categoryIds = posts.stream().map(Post::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var coverIds = posts.stream().map(Post::getCoverImageId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return new References(repository.categories(categoryIds).stream()
                .collect(Collectors.toMap(Category::getId, BlogService::categoryView)),
                repository.media(coverIds).stream().collect(Collectors.toMap(Media::id, BlogService::coverImage)));
    }

    private static CategoryView categoryView(Category category) {
        return new CategoryView(category.getId(), category.getName(), category.getSlug());
    }

    private static AdminCategory adminCategory(Category category) {
        return new AdminCategory(category.getId(), category.getName(), category.getSlug(), category.getVersion(),
                category.getCreatedBy(), category.getUpdatedBy(), category.getCreatedAt(), category.getUpdatedAt());
    }

    static CoverImage coverImage(Media media) {
        return new CoverImage(media.id(), media.secureUrl(), media.width(), media.height());
    }

    private record References(Map<String, CategoryView> categories, Map<String, CoverImage> covers) {
        CategoryView category(Post post) {
            return categories.get(post.getCategoryId());
        }

        CoverImage cover(Post post) {
            return covers.get(post.getCoverImageId());
        }
    }
}
