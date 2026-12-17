package com.searchjob.blog.controller;

import static com.searchjob.blog.service.BlogService.SLUG_LIMIT;

import com.searchjob.blog.controller.dto.BlogRequests;
import com.searchjob.blog.service.BlogService;
import com.searchjob.blog.service.dto.BlogViews.CategoryView;
import com.searchjob.blog.service.dto.BlogViews.PageView;
import com.searchjob.blog.service.dto.BlogViews.PublicPost;
import com.searchjob.blog.service.dto.BlogViews.PublicPostDetail;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/blog")
@Tag(name = "Blog")
class PublicBlogController {
    private final BlogService blog;

    PublicBlogController(BlogService blog) {
        this.blog = blog;
    }

    @GetMapping("/posts")
    PageView<PublicPost> listPublishedPosts(@RequestParam(defaultValue = "1") @Min(1) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize,
            @RequestParam(required = false) @Size(max = SLUG_LIMIT)
            @Pattern(regexp = BlogRequests.SLUG_PATTERN) String category) {
        return blog.publishedPosts(page, pageSize, category);
    }

    @GetMapping("/posts/{slug}")
    PublicPostDetail getPublishedPost(@PathVariable String slug) {
        return blog.publishedPost(slug);
    }

    @GetMapping("/categories")
    List<CategoryView> listBlogCategories() {
        return blog.publicCategories();
    }
}
