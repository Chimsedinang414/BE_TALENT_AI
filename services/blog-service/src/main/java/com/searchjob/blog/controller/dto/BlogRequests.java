package com.searchjob.blog.controller.dto;

import static com.searchjob.blog.service.BlogService.SLUG_LIMIT;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.searchjob.blog.service.dto.PostCommands;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class BlogRequests {
    private BlogRequests() {}

    public static final String SLUG_PATTERN = "[a-z0-9]+(?:-[a-z0-9]+)*";
    private static final int TITLE_LIMIT = 200;
    private static final int EXCERPT_LIMIT = 500;
    private static final int MARKDOWN_LIMIT = 100_000;
    private static final int CATEGORY_LIMIT = 100;

    public record CreatePost(
            @NotBlank @Size(max = TITLE_LIMIT) String title,
            @Pattern(regexp = SLUG_PATTERN) @Size(max = SLUG_LIMIT) String slug,
            @Size(max = EXCERPT_LIMIT) String excerpt,
            @Size(max = MARKDOWN_LIMIT) String contentMarkdown,
            @Size(max = 36) String categoryId,
            @Size(max = 36) String coverImageId) {
        public PostCommands.Create toCommand() {
            return new PostCommands.Create(title, slug, excerpt, contentMarkdown, categoryId, coverImageId);
        }
    }

    public static final class UpdatePost {
        @JsonProperty @NotNull @PositiveOrZero Long version;
        @JsonProperty @JsonSetter(nulls = Nulls.FAIL) @Size(max = TITLE_LIMIT) String title;
        @JsonProperty @JsonSetter(nulls = Nulls.FAIL) @Pattern(regexp = SLUG_PATTERN)
        @Size(max = SLUG_LIMIT) String slug;
        @JsonProperty @JsonSetter(nulls = Nulls.FAIL) @Size(max = EXCERPT_LIMIT) String excerpt;
        @JsonProperty @JsonSetter(nulls = Nulls.FAIL) @Size(max = MARKDOWN_LIMIT) String contentMarkdown;
        @JsonProperty @Size(max = 36) String categoryId;
        @JsonProperty @Size(max = 36) String coverImageId;
        @JsonIgnore boolean categoryProvided;
        @JsonIgnore boolean coverProvided;

        public PostCommands.Update toCommand() {
            return new PostCommands.Update(version, title, slug, excerpt, contentMarkdown, categoryId,
                    categoryProvided, coverImageId, coverProvided);
        }

        @JsonSetter
        public void setCategoryId(String categoryId) {
            this.categoryId = categoryId;
            categoryProvided = true;
        }

        @JsonSetter
        public void setCoverImageId(String coverImageId) {
            this.coverImageId = coverImageId;
            coverProvided = true;
        }
    }

    public record Version(@NotNull @PositiveOrZero Long version) {}

    public record CreateCategory(@NotBlank @Size(max = CATEGORY_LIMIT) String name) {}

    public record UpdateCategory(@NotNull @PositiveOrZero Long version, @NotBlank @Size(max = CATEGORY_LIMIT)
                          String name) {}
}
