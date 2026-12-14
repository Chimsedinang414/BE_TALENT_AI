package com.searchjob.blog;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.searchjob.blog.BlogDocuments.Category;
import com.searchjob.blog.BlogDocuments.Media;
import com.searchjob.blog.BlogDocuments.Post;
import com.searchjob.blog.BlogDocuments.Status;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
class BlogStore {
    private final MongoTemplate mongo;

    BlogStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    Post post(String id) {
        return mongo.findById(id, Post.class);
    }

    Post publishedPost(String slug) {
        return mongo.findOne(query(where("slug").is(slug).and("status").is(Status.PUBLISHED)), Post.class);
    }

    Page<Post> posts(Status status, String categoryId, Pageable page) {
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

    Post save(Post post) {
        return mongo.save(post);
    }

    Post insert(Post post) {
        return mongo.insert(post);
    }

    Category category(String id) {
        return mongo.findById(id, Category.class);
    }

    Category categoryBySlug(String slug) {
        return mongo.findOne(query(where("slug").is(slug)), Category.class);
    }

    Category save(Category category) {
        return mongo.save(category);
    }

    Category insert(Category category) {
        return mongo.insert(category);
    }

    List<Category> categories() {
        return mongo.find(new Query().with(Sort.by("name", "id")), Category.class);
    }

    List<Category> categories(Set<String> ids) {
        return ids.isEmpty() ? List.of() : mongo.find(query(where("id").in(ids)), Category.class);
    }

    Media media(String id) {
        return mongo.findById(id, Media.class);
    }

    List<Media> media(Set<String> ids) {
        return ids.isEmpty() ? List.of() : mongo.find(query(where("id").in(ids)), Media.class);
    }

    Media insert(Media media) {
        return mongo.insert(media);
    }
}
