package com.searchjob.blog.service.dto;

public final class PostCommands {
    private PostCommands() {}

    public record Create(String title, String slug, String excerpt, String contentMarkdown, String categoryId,
                         String coverImageId) {}

    public record Update(long version, String title, String slug, String excerpt, String contentMarkdown,
                         String categoryId, boolean categoryProvided, String coverImageId, boolean coverProvided) {}
}
