package com.searchjob.blog.service;

import static com.searchjob.blog.exception.BlogException.invalidImage;

import com.searchjob.blog.document.BlogDocuments.Media;
import com.searchjob.blog.integration.cloudinary.CloudinaryCoverStorage;
import com.searchjob.blog.repository.BlogRepository;
import com.searchjob.blog.service.dto.BlogViews.CoverImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Service;

@Service
public class BlogMediaService {
    private static final List<String> FORMATS = List.of("jpg", "png", "webp");
    private static final long MAX_PIXELS = 25_000_000L;

    private final BlogRepository repository;
    private final CloudinaryCoverStorage storage;

    BlogMediaService(BlogRepository repository, CloudinaryCoverStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public CoverImage upload(byte[] bytes, String actor) {
        if (bytes.length == 0) {
            throw invalidImage();
        }
        String format;
        try {
            format = detectFormat(bytes);
        } catch (IOException unreadable) {
            throw invalidImage();
        }

        String id = UUID.randomUUID().toString();
        var uploaded = storage.upload(bytes, format, id);
        var media = new Media(id, uploaded.publicId(), uploaded.secureUrl(), format, uploaded.width(),
                uploaded.height(), actor, Instant.now().truncatedTo(ChronoUnit.MILLIS));
        return BlogService.coverImage(repository.insert(media));
    }

    private static String detectFormat(byte[] bytes) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalidImage();
            }
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                String name = reader.getFormatName().toLowerCase(Locale.ROOT);
                String format = "jpeg".equals(name) ? "jpg" : name;
                if (!FORMATS.contains(format)) {
                    throw invalidImage();
                }
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > MAX_PIXELS) {
                    throw invalidImage();
                }
                return format;
            } finally {
                reader.dispose();
            }
        }
    }
}
