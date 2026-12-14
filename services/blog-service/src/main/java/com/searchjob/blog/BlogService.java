package com.searchjob.blog;

import static com.searchjob.blog.BlogDocuments.Status.PUBLISHED;
import static com.searchjob.blog.BlogRequests.SLUG_LIMIT;

import com.searchjob.blog.BlogDocuments.Action;
import com.searchjob.blog.BlogDocuments.Category;
import com.searchjob.blog.BlogDocuments.Media;
import com.searchjob.blog.BlogDocuments.Post;
import com.searchjob.blog.BlogDocuments.Revision;
import com.searchjob.blog.BlogDocuments.Status;
import com.searchjob.blog.BlogViews.AdminCategory;
import com.searchjob.blog.BlogViews.AdminPost;
import com.searchjob.blog.BlogViews.AdminPostDetail;
import com.searchjob.blog.BlogViews.CategoryView;
import com.searchjob.blog.BlogViews.CoverImage;
import com.searchjob.blog.BlogViews.PageView;
import com.searchjob.blog.BlogViews.PublicPost;
import com.searchjob.blog.BlogViews.PublicPostDetail;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
class BlogService {
    private static final Sort PUBLIC_ORDER = Sort.by(Sort.Direction.DESC, "firstPublishedAt", "id");
    private static final Sort ADMIN_ORDER = Sort.by(Sort.Direction.DESC, "updatedAt", "id");
    private final BlogStore store;
    private final BlogMarkdown markdown;

    BlogService(BlogStore store, BlogMarkdown markdown) {
        this.store = store;
        this.markdown = markdown;
    }

    PageView<PublicPost> publishedPosts(int page, int size, String categorySlug) {
        Category category = categorySlug == null ? null : store.categoryBySlug(categorySlug);
        var request = PageRequest.of(page - 1, size, PUBLIC_ORDER);
        if (categorySlug != null && category == null) {
            return PageView.from(Page.empty(request));
        }
        var posts = store.posts(PUBLISHED, category == null ? null : category.id, request);
        var references = references(posts.getContent());
        return PageView.from(posts.map(post -> new PublicPost(post.id, post.title, post.slug, post.excerpt,
                references.cover(post), references.category(post), post.firstPublishedAt)));
    }

    PublicPostDetail publishedPost(String slug) {
        Post post = store.publishedPost(slug);
        if (post == null) {
            throw BlogException.notFound("Blog post not found.");
        }
        var references = references(List.of(post));
        return new PublicPostDetail(post.id, post.title, post.slug, post.excerpt, references.cover(post),
                references.category(post), post.firstPublishedAt, post.contentHtml);
    }

    PageView<AdminPost> adminPosts(int page, int size, Status status) {
        var posts = store.posts(status, null, PageRequest.of(page - 1, size, ADMIN_ORDER));
        var references = references(posts.getContent());
        return PageView.from(posts.map(post -> new AdminPost(post.id, post.title, post.slug, post.excerpt,
                references.cover(post), references.category(post), post.status, post.version, post.firstPublishedAt,
                post.updatedAt)));
    }

    AdminPostDetail adminPost(String id) {
        return adminDetail(requirePost(id));
    }

    AdminPostDetail createPost(BlogRequests.CreatePost input, String actor) {
        validateReferences(input.categoryId(), input.coverImageId());
        Post post = new Post();
        post.id = UUID.randomUUID().toString();
        post.title = input.title().strip();
        post.excerpt = input.excerpt();
        setMarkdown(post, input.contentMarkdown() == null ? "" : input.contentMarkdown());
        post.categoryId = input.categoryId();
        post.coverImageId = input.coverImageId();
        post.status = Status.DRAFT;
        post.createdBy = actor;
        post.createdAt = now();
        record(post, Action.CREATED, actor, null, 0);
        Post created = withSlug(input.slug(), post.title, "post", slug -> {
            post.slug = slug;
            return store.insert(post);
        });
        return adminDetail(created);
    }

    AdminPostDetail updatePost(String id, BlogRequests.UpdatePost input, String actor) {
        Post post = requirePost(id);
        requireVersion(post.version, input.version);
        if (input.slug != null && !input.slug.equals(post.slug)) {
            if (post.firstPublishedAt != null) {
                throw BlogException.conflict("SLUG_LOCKED", "The slug is fixed after first publication.");
            }
            post.slug = input.slug;
        }
        if (input.title != null) {
            if (input.title.isBlank()) {
                throw BlogException.invalid("The title must not be blank.");
            }
            post.title = input.title.strip();
        }
        if (input.excerpt != null) {
            post.excerpt = input.excerpt;
        }
        if (input.contentMarkdown != null) {
            if (post.status == PUBLISHED && input.contentMarkdown.isBlank()) {
                throw BlogException.invalid("Published posts require content.");
            }
            setMarkdown(post, input.contentMarkdown);
        }
        validateReferences(input.categoryId, input.coverImageId);
        if (input.categoryProvided) {
            post.categoryId = input.categoryId;
        }
        if (input.coverProvided) {
            post.coverImageId = input.coverImageId;
        }
        record(post, Action.UPDATED, actor, post.status, post.version + 1);
        try {
            return adminDetail(store.save(post));
        } catch (DuplicateKeyException duplicate) {
            throw slugConflict();
        }
    }

    AdminPostDetail publish(String id, long version, String actor) {
        Post post = requirePost(id);
        requireVersion(post.version, version);
        if (post.status == PUBLISHED) {
            throw BlogException.conflict("INVALID_POST_STATUS", "The post is already published.");
        }
        if (post.contentMarkdown.isBlank()) {
            throw BlogException.invalid("Post content is required before publishing.");
        }
        Status before = post.status;
        post.status = PUBLISHED;
        record(post, Action.PUBLISHED, actor, before, post.version + 1);
        if (post.firstPublishedAt == null) {
            post.firstPublishedAt = post.updatedAt;
        }
        return adminDetail(store.save(post));
    }

    AdminPostDetail hide(String id, long version, String actor) {
        Post post = requirePost(id);
        requireVersion(post.version, version);
        if (post.status != PUBLISHED) {
            throw BlogException.conflict("INVALID_POST_STATUS", "Only published posts can be hidden.");
        }
        post.status = Status.HIDDEN;
        record(post, Action.HIDDEN, actor, PUBLISHED, post.version + 1);
        return adminDetail(store.save(post));
    }

    List<CategoryView> publicCategories() {
        return store.categories().stream().map(BlogService::categoryView).toList();
    }

    List<AdminCategory> adminCategories() {
        return store.categories().stream().map(BlogService::adminCategory).toList();
    }

    AdminCategory createCategory(String name, String actor) {
        Category category = new Category();
        category.id = UUID.randomUUID().toString();
        category.name = name.strip();
        category.createdBy = actor;
        category.updatedBy = actor;
        category.createdAt = now();
        category.updatedAt = category.createdAt;
        return adminCategory(withSlug(null, category.name, "category", slug -> {
            category.slug = slug;
            return store.insert(category);
        }));
    }

    AdminCategory updateCategory(String id, BlogRequests.UpdateCategory input, String actor) {
        Category category = store.category(id);
        if (category == null) {
            throw BlogException.notFound("Blog category not found.");
        }
        requireVersion(category.version, input.version());
        category.name = input.name().strip();
        category.updatedBy = actor;
        category.updatedAt = now();
        return adminCategory(store.save(category));
    }

    private Post requirePost(String id) {
        Post post = store.post(id);
        if (post == null) {
            throw BlogException.notFound("Blog post not found.");
        }
        return post;
    }

    private void validateReferences(String categoryId, String coverImageId) {
        if (categoryId != null && store.category(categoryId) == null) {
            throw BlogException.invalid("The category does not exist.");
        }
        if (coverImageId != null && store.media(coverImageId) == null) {
            throw BlogException.invalid("The cover image does not exist.");
        }
    }

    private void setMarkdown(Post post, String content) {
        post.contentMarkdown = content;
        post.contentHtml = markdown.render(content);
    }

    private static void record(Post post, Action action, String actor, Status before, long version) {
        post.updatedAt = action == Action.CREATED ? post.createdAt : now();
        post.updatedBy = actor;
        post.history.add(new Revision(action, actor, post.updatedAt, version, before, post.status));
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

    static String slugify(String title, String fallback) {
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
        return new AdminPostDetail(post.id, post.title, post.slug, post.excerpt, post.contentMarkdown,
                post.contentHtml, post.coverImageId, references.cover(post), post.categoryId,
                references.category(post), post.status, post.version, post.firstPublishedAt, post.createdBy,
                post.createdAt, post.updatedBy, post.updatedAt, List.copyOf(post.history));
    }

    private References references(List<Post> posts) {
        var categoryIds = posts.stream().map(post -> post.categoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var coverIds = posts.stream().map(post -> post.coverImageId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return new References(store.categories(categoryIds).stream()
                .collect(Collectors.toMap(category -> category.id, BlogService::categoryView)),
                store.media(coverIds).stream().collect(Collectors.toMap(Media::id, BlogService::coverImage)));
    }

    private static CategoryView categoryView(Category category) {
        return new CategoryView(category.id, category.name, category.slug);
    }

    private static AdminCategory adminCategory(Category category) {
        return new AdminCategory(category.id, category.name, category.slug, category.version, category.createdBy,
                category.updatedBy, category.createdAt, category.updatedAt);
    }

    static CoverImage coverImage(Media media) {
        return new CoverImage(media.id(), media.secureUrl(), media.width(), media.height());
    }

    private record References(Map<String, CategoryView> categories, Map<String, CoverImage> covers) {
        CategoryView category(Post post) {
            return categories.get(post.categoryId);
        }

        CoverImage cover(Post post) {
            return covers.get(post.coverImageId);
        }
    }
}
