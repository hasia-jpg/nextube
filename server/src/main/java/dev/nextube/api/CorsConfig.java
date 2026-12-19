package dev.nextube.api;

import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Lets a browser on another site call the API directly. Off unless {@code nextube.cors.allowed-origins}
 * (environment variable {@code NEXTUBE_CORS_ORIGINS}) lists origins, e.g.
 * {@code https://nextube.vercel.app}. Not needed when the frontend reaches the API through a proxy or a
 * Vercel rewrite, because then every call comes from the same site.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final String[] origins;

    public CorsConfig(@Value("${nextube.cors.allowed-origins:}") String allowedOrigins) {
        this.origins = parseOrigins(allowedOrigins);
    }

    /** Splits a comma-separated list; blanks and a trailing slash are dropped. */
    static String[] parseOrigins(String text) {
        if (text == null) {
            return new String[0];
        }
        return Arrays.stream(text.split(","))
                .map(String::trim)
                .map(origin -> origin.replaceAll("/+$", ""))
                .filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (origins.length == 0) {
            return;
        }
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "Accept", "X-Nextube-Session", "X-Nextube-Access")
                .maxAge(3600);
    }
}
