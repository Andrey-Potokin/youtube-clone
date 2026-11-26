package com.youtubeclone.service;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class SlugService {

    private static final Pattern NON_SLUG = Pattern.compile("[^a-z0-9]+");
    private static final Pattern EDGE_DASH = Pattern.compile("^-+|-+$");

    public String slugify(String input) {
        String normalized = NON_SLUG.matcher(input.toLowerCase(Locale.ROOT)).replaceAll("-");
        return EDGE_DASH.matcher(normalized).replaceAll("");
    }

    public String uniqueChannelSlug(String base, java.util.function.Predicate<String> exists) {
        String slug = slugify(base);
        if (slug.isBlank()) {
            slug = "channel";
        }
        String candidate = slug;
        int suffix = 1;
        while (exists.test(candidate)) {
            candidate = slug + "-" + suffix++;
        }
        return candidate;
    }
}