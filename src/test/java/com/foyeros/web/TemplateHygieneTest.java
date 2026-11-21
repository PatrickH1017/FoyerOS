package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Checks on the page files themselves (no server, no database).
 *
 * The site's security policy lets the browser load styles and scripts only from this site. A style or script
 * written inside a page is silently ignored by the browser, so it would look fine in a quick check of the
 * code and be broken on screen. These tests catch that, and catch a new page that forgot to link the stylesheet.
 */
class TemplateHygieneTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    private static final Pattern INLINE_STYLE = Pattern.compile("(?i)\\sstyle\\s*=|<style\\b");
    private static final Pattern INLINE_SCRIPT = Pattern.compile("(?i)<script\\b|\\son[a-z]+\\s*=|href\\s*=\\s*\"javascript:");

    /** Every .html file under templates, including the shared pieces in "fragments". */
    private static List<Path> allTemplates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(p -> p.toString().endsWith(".html")).toList();
        }
    }

    /** The files that are a whole page (they have their own head), as opposed to a shared piece. */
    private static List<Path> pages() throws IOException {
        return allTemplates().stream()
                .filter(p -> !p.toString().replace('\\', '/').contains("/fragments/"))
                .toList();
    }

    @Test
    void theTestsAreLookingAtTheRealTemplates() throws IOException {
        // Guards against these checks passing for no reason because the folder path is wrong.
        assertThat(pages()).hasSizeGreaterThan(15);
        assertThat(allTemplates()).anyMatch(p -> p.endsWith("desk.html"));
        assertThat(STYLESHEET).exists();
    }

    @Test
    void noPageWritesAStyleInsideItself() throws IOException {
        List<Path> offenders = allTemplates().stream().filter(p -> matches(p, INLINE_STYLE)).toList();
        assertThat(offenders).as("pages with an inline style, which the browser would ignore").isEmpty();
    }

    @Test
    void noPageRunsAScriptInsideItself() throws IOException {
        List<Path> offenders = allTemplates().stream().filter(p -> matches(p, INLINE_SCRIPT)).toList();
        assertThat(offenders).as("pages with an inline script or event handler, which the browser would ignore").isEmpty();
    }

    @Test
    void everyWholePageLinksTheStylesheet() throws IOException {
        List<Path> offenders = pages().stream()
                .filter(p -> !read(p).contains("th:href=\"@{/css/app.css}\""))
                .toList();
        assertThat(offenders).as("pages that do not link the stylesheet").isEmpty();
    }

    @Test
    void theStylesheetLoadsNothingFromAnotherSite() {
        String css = read(STYLESHEET);
        assertThat(css).doesNotContain("http:").doesNotContain("https:").doesNotContain("@import");
    }

    private static boolean matches(Path file, Pattern pattern) {
        return pattern.matcher(read(file)).find();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
    }
}
