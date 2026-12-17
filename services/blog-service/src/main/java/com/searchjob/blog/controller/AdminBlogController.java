package com.searchjob.blog.controller;

import com.searchjob.blog.controller.dto.BlogRequests;
import com.searchjob.blog.exception.BlogException;
import com.searchjob.blog.model.Status;
import com.searchjob.blog.service.BlogMediaService;
import com.searchjob.blog.service.BlogService;
import com.searchjob.blog.service.dto.BlogViews.AdminCategory;
import com.searchjob.blog.service.dto.BlogViews.AdminPost;
import com.searchjob.blog.service.dto.BlogViews.AdminPostDetail;
import com.searchjob.blog.service.dto.BlogViews.CoverImage;
import com.searchjob.blog.service.dto.BlogViews.PageView;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/blog")
@Tag(name = "Admin Blog")
@SecurityRequirement(name = "bearerAuth")
class AdminBlogController {
    private final BlogService blog;
    private final BlogMediaService media;

    AdminBlogController(BlogService blog, BlogMediaService media) {
        this.blog = blog;
        this.media = media;
    }

    @GetMapping("/posts")
    PageView<AdminPost> listAdminBlogPosts(@RequestParam(defaultValue = "1") @Min(1) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize,
            @RequestParam(required = false) Status status) {
        return blog.adminPosts(page, pageSize, status);
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    AdminPostDetail createBlogPost(@Valid @RequestBody BlogRequests.CreatePost input, Principal principal) {
        return blog.createPost(input.toCommand(), principal.getName());
    }

    @GetMapping("/posts/{id}")
    AdminPostDetail getAdminBlogPost(@PathVariable String id) {
        return blog.adminPost(id);
    }

    @PatchMapping("/posts/{id}")
    AdminPostDetail updateBlogPost(@PathVariable String id, @Valid @RequestBody BlogRequests.UpdatePost input,
            Principal principal) {
        return blog.updatePost(id, input.toCommand(), principal.getName());
    }

    @PostMapping("/posts/{id}/publish")
    AdminPostDetail publishBlogPost(@PathVariable String id, @Valid @RequestBody BlogRequests.Version input,
            Principal principal) {
        return blog.publish(id, input.version(), principal.getName());
    }

    @PostMapping("/posts/{id}/hide")
    AdminPostDetail hideBlogPost(@PathVariable String id, @Valid @RequestBody BlogRequests.Version input,
            Principal principal) {
        return blog.hide(id, input.version(), principal.getName());
    }

    @GetMapping("/categories")
    List<AdminCategory> listAdminBlogCategories() {
        return blog.adminCategories();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    AdminCategory createBlogCategory(@Valid @RequestBody BlogRequests.CreateCategory input, Principal principal) {
        return blog.createCategory(input.name(), principal.getName());
    }

    @PatchMapping("/categories/{id}")
    AdminCategory updateBlogCategory(@PathVariable String id, @Valid @RequestBody BlogRequests.UpdateCategory input,
            Principal principal) {
        return blog.updateCategory(id, input.version(), input.name(), principal.getName());
    }

    @PostMapping(path = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    CoverImage uploadBlogCover(@RequestPart MultipartFile file, Principal principal) {
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException unreadable) {
            throw BlogException.invalidImage();
        }
        return media.upload(bytes, principal.getName());
    }
}
