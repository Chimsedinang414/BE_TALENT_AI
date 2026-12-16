package com.searchjob.blog.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.searchjob.blog.document.BlogDocuments.Category;
import com.searchjob.blog.document.BlogDocuments.Media;
import com.searchjob.blog.document.BlogDocuments.Post;
import com.searchjob.blog.model.Status;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class BlogRepository {
    private static final Sort PUBLIC_ORDER = Sort.by(Sort.Direction.DESC, "firstPublishedAt", "id");
    private static final Sort ADMIN_ORDER = Sort.by(Sort.Direction.DESC, "updatedAt", "id");

    private final MongoTemplate mongo;

    BlogRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Post post(String id) {
        return mongo.findById(id, Post.class);
    }

    public Post publishedPost(String slug) {
        return mongo.findOne(query(where("slug").is(slug).and("status").is(Status.PUBLISHED)), Post.class);
    }

    public Page<Post> publishedPosts(String categoryId, int page, int size) {
        return posts(Status.PUBLISHED, categoryId, PageRequest.of(page - 1, size, PUBLIC_ORDER));
    }

    public Page<Post> adminPosts(Status status, int page, int size) {
        return posts(status, null, PageRequest.of(page - 1, size, ADMIN_ORDER));
    }

    private Page<Post> posts(Status status, String categoryId, Pageable page) {
        Query filter = new Query();
        if (status != null) {
            filter.addCriteria(where("status").is(status));
        }
        if (categoryId != null) {
            filter.addCriteria(where("categoryId").is(categoryId));
        }
        Query summary = Query.of(filter).with(page);
        summary.fields().exclude("contentMarkdown", "contentHtml", "history");
        return PageableExecutionUtils.getPage(mongo.find(summary, Post.class), page,
                () -> mongo.count(filter, Post.class));
    }

    public Post save(Post post) {
        return mongo.save(post);
    }

    public Post insert(Post post) {
        return mongo.insert(post);
    }

    public Category category(String id) {
        return mongo.findById(id, Category.class);
    }

    public Category categoryBySlug(String slug) {
        return mongo.findOne(query(where("slug").is(slug)), Category.class);
    }

    public Category save(Category category) {
        return mongo.save(category);
    }

    public Category insert(Category category) {
        return mongo.insert(category);
    }

    public List<Category> categories() {
        return mongo.find(new Query().with(Sort.by("name", "id")), Category.class);
    }

    public List<Category> categories(Set<String> ids) {
        return ids.isEmpty() ? List.of() : mongo.find(query(where("id").in(ids)), Category.class);
    }

    public Media media(String id) {
        return mongo.findById(id, Media.class);
    }

    public List<Media> media(Set<String> ids) {
        return ids.isEmpty() ? List.of() : mongo.find(query(where("id").in(ids)), Media.class);
    }

    public Media insert(Media media) {
        return mongo.insert(media);
    }
}
