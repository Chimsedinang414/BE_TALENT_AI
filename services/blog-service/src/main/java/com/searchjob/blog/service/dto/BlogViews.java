package com.searchjob.blog.service.dto;

import com.searchjob.blog.model.Revision;
import com.searchjob.blog.model.Status;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;

public final class BlogViews {
    private BlogViews() {}

    public record PageView<T>(List<T> items, Pagination meta) {
        public static <T> PageView<T> from(Page<T> page) {
            return new PageView<>(page.getContent(), new Pagination(page.getNumber() + 1, page.getSize(),
                    page.getTotalElements(), page.getTotalPages()));
        }
    }

    public record Pagination(int page, int pageSize, long totalItems, int totalPages) {}

    public record CoverImage(String id, String url, int width, int height) {}

    public record CategoryView(String id, String name, String slug) {}

    public record AdminCategory(String id, String name, String slug, long version, String createdBy, String updatedBy,
                         Instant createdAt, Instant updatedAt) {}

    public record PublicPost(String id, String title, String slug, String excerpt, CoverImage coverImage,
                      CategoryView category, Instant firstPublishedAt) {}

    public record PublicPostDetail(String id, String title, String slug, String excerpt, CoverImage coverImage,
                            CategoryView category, Instant firstPublishedAt, String contentHtml) {}

    public record AdminPost(String id, String title, String slug, String excerpt, CoverImage coverImage,
                     CategoryView category, Status status, long version, Instant firstPublishedAt,
                     Instant updatedAt) {}

    public record AdminPostDetail(String id, String title, String slug, String excerpt, String contentMarkdown,
                           String contentHtml, String coverImageId, CoverImage coverImage, String categoryId,
                           CategoryView category, Status status, long version, Instant firstPublishedAt,
                           String createdBy, Instant createdAt, String updatedBy, Instant updatedAt,
                           List<Revision> history) {}
}
