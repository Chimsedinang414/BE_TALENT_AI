package com.searchjob.blog.service;

import java.net.URI;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.UrlSanitizer;
import org.springframework.stereotype.Component;

@Component
class BlogMarkdown {
    private final Parser parser = Parser.builder().build();
    private final HtmlRenderer renderer = HtmlRenderer.builder()
            .escapeHtml(true)
            .sanitizeUrls(true)
            .urlSanitizer(new UrlSanitizer() {
                @Override
                public String sanitizeLinkUrl(String url) {
                    try {
                        URI uri = URI.create(url);
                        if (uri.isAbsolute()) {
                            return webUrl(uri, "https") || webUrl(uri, "http") ? url : "";
                        }
                        return uri.getRawAuthority() == null && !url.startsWith("//") ? url : "";
                    } catch (IllegalArgumentException invalid) {
                        return "";
                    }
                }

                @Override
                public String sanitizeImageUrl(String url) {
                    try {
                        return webUrl(URI.create(url), "https") ? url : "";
                    } catch (IllegalArgumentException invalid) {
                        return "";
                    }
                }
            })
            .attributeProviderFactory(context -> (node, tag, attributes) -> {
                if ("".equals(attributes.get("href"))) {
                    attributes.remove("href");
                }
                if ("".equals(attributes.get("src"))) {
                    attributes.remove("src");
                }
                if ("img".equals(tag)) {
                    attributes.put("loading", "lazy");
                    attributes.put("referrerpolicy", "no-referrer");
                }
            })
            .build();

    String render(String markdown) {
        return renderer.render(parser.parse(markdown));
    }

    private static boolean webUrl(URI uri, String scheme) {
        return scheme.equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    }
}
