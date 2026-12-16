package com.searchjob.blog.document;

import com.searchjob.blog.model.Revision;
import com.searchjob.blog.model.Status;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

public final class BlogDocuments {
    private BlogDocuments() {}

    // These aliases preserve the type tags written before the documents moved packages.
    @Document("posts")
    @TypeAlias("com.searchjob.blog.BlogDocuments$Post")
    public static class Post {
        @Id private String id;
        @Version private Long version;
        private String title;
        private String slug;
        private String excerpt;
        private String contentMarkdown;
        private String contentHtml;
        private String coverImageId;
        private String categoryId;
        private Status status;
        private String createdBy;
        private String updatedBy;
        private Instant createdAt;
        private Instant updatedAt;
        private Instant firstPublishedAt;
        private List<Revision> history = new ArrayList<>();

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public Long getVersion() {
            return version;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getSlug() {
            return slug;
        }

        public void setSlug(String slug) {
            this.slug = slug;
        }

        public String getExcerpt() {
            return excerpt;
        }

        public void setExcerpt(String excerpt) {
            this.excerpt = excerpt;
        }

        public String getContentMarkdown() {
            return contentMarkdown;
        }

        public void setContentMarkdown(String contentMarkdown) {
            this.contentMarkdown = contentMarkdown;
        }

        public String getContentHtml() {
            return contentHtml;
        }

        public void setContentHtml(String contentHtml) {
            this.contentHtml = contentHtml;
        }

        public String getCoverImageId() {
            return coverImageId;
        }

        public void setCoverImageId(String coverImageId) {
            this.coverImageId = coverImageId;
        }

        public String getCategoryId() {
            return categoryId;
        }

        public void setCategoryId(String categoryId) {
            this.categoryId = categoryId;
        }

        public Status getStatus() {
            return status;
        }

        public void setStatus(Status status) {
            this.status = status;
        }

        public String getCreatedBy() {
            return createdBy;
        }

        public void setCreatedBy(String createdBy) {
            this.createdBy = createdBy;
        }

        public String getUpdatedBy() {
            return updatedBy;
        }

        public void setUpdatedBy(String updatedBy) {
            this.updatedBy = updatedBy;
        }

        public Instant getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(Instant createdAt) {
            this.createdAt = createdAt;
        }

        public Instant getUpdatedAt() {
            return updatedAt;
        }

        public void setUpdatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
        }

        public Instant getFirstPublishedAt() {
            return firstPublishedAt;
        }

        public void setFirstPublishedAt(Instant firstPublishedAt) {
            this.firstPublishedAt = firstPublishedAt;
        }

        public List<Revision> getHistory() {
            return history;
        }
    }

    @Document("categories")
    @TypeAlias("com.searchjob.blog.BlogDocuments$Category")
    public static class Category {
        @Id private String id;
        @Version private Long version;
        private String name;
        private String slug;
        private String createdBy;
        private String updatedBy;
        private Instant createdAt;
        private Instant updatedAt;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public Long getVersion() {
            return version;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getSlug() {
            return slug;
        }

        public void setSlug(String slug) {
            this.slug = slug;
        }

        public String getCreatedBy() {
            return createdBy;
        }

        public void setCreatedBy(String createdBy) {
            this.createdBy = createdBy;
        }

        public String getUpdatedBy() {
            return updatedBy;
        }

        public void setUpdatedBy(String updatedBy) {
            this.updatedBy = updatedBy;
        }

        public Instant getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(Instant createdAt) {
            this.createdAt = createdAt;
        }

        public Instant getUpdatedAt() {
            return updatedAt;
        }

        public void setUpdatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
        }
    }

    @Document("media_assets")
    @TypeAlias("com.searchjob.blog.BlogDocuments$Media")
    public record Media(@Id String id, String cloudinaryPublicId, String secureUrl, String format,
                 int width, int height, String uploadedBy, Instant createdAt) {}
}
