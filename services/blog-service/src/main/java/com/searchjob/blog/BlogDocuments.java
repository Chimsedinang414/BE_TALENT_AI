package com.searchjob.blog;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

final class BlogDocuments {
    enum Status { DRAFT, PUBLISHED, HIDDEN }

    enum Action { CREATED, UPDATED, PUBLISHED, HIDDEN }

    record Revision(Action action, String actorId, Instant occurredAt, long version, Status fromStatus,
                    Status toStatus) {}

    @Document("posts")
    static class Post {
        @Id String id;
        @Version Long version;
        String title;
        String slug;
        String excerpt;
        String contentMarkdown;
        String contentHtml;
        String coverImageId;
        String categoryId;
        Status status;
        String createdBy;
        String updatedBy;
        Instant createdAt;
        Instant updatedAt;
        Instant firstPublishedAt;
        List<Revision> history = new ArrayList<>();
    }

    @Document("categories")
    static class Category {
        @Id String id;
        @Version Long version;
        String name;
        String slug;
        String createdBy;
        String updatedBy;
        Instant createdAt;
        Instant updatedAt;
    }

    @Document("media_assets")
    record Media(@Id String id, String cloudinaryPublicId, String secureUrl, String format,
                 int width, int height, String uploadedBy, Instant createdAt) {}
}
