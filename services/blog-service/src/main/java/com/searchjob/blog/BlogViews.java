package com.searchjob.blog;

import com.searchjob.blog.BlogDocuments.Revision;
import com.searchjob.blog.BlogDocuments.Status;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;

final class BlogViews {
    record PageView<T>(List<T> items, Pagination meta) {
        static <T> PageView<T> from(Page<T> page) {
            return new PageView<>(page.getContent(), new Pagination(page.getNumber() + 1, page.getSize(),
                    page.getTotalElements(), page.getTotalPages()));
        }
    }

    record Pagination(int page, int pageSize, long totalItems, int totalPages) {}

    record CoverImage(String id, String url, int width, int height) {}

    record CategoryView(String id, String name, String slug) {}

    record AdminCategory(String id, String name, String slug, long version, String createdBy, String updatedBy,
                         Instant createdAt, Instant updatedAt) {}

    record PublicPost(String id, String title, String slug, String excerpt, CoverImage coverImage,
                      CategoryView category, Instant firstPublishedAt) {}

    record PublicPostDetail(String id, String title, String slug, String excerpt, CoverImage coverImage,
                            CategoryView category, Instant firstPublishedAt, String contentHtml) {}

    record AdminPost(String id, String title, String slug, String excerpt, CoverImage coverImage,
                     CategoryView category, Status status, long version, Instant firstPublishedAt,
                     Instant updatedAt) {}

    record AdminPostDetail(String id, String title, String slug, String excerpt, String contentMarkdown,
                           String contentHtml, String coverImageId, CoverImage coverImage, String categoryId,
                           CategoryView category, Status status, long version, Instant firstPublishedAt,
                           String createdBy, Instant createdAt, String updatedBy, Instant updatedAt,
                           List<Revision> history) {}
}
