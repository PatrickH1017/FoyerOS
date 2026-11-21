package com.foyeros.lookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * Keeps the palette in one piece. The same color names live in three places that nothing else ties
 * together: this code, the database's CHECK rule, and the stylesheet. If they drift apart, a color is
 * accepted but cannot be stored, or is stored but cannot be drawn. No database or server is needed.
 */
class TagColorTest {

    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V7__color_tags.sql");

    private static Set<String> names() {
        return Arrays.stream(TagColor.values()).map(TagColor::value).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    void everyColorHasALightAndADarkStyleInTheStylesheet() throws IOException {
        String css = Files.readString(STYLESHEET);
        for (TagColor color : TagColor.values()) {
            Matcher rule = Pattern.compile("\\.tag-" + color.name().toLowerCase(Locale.ROOT) + "\\s*\\{").matcher(css);
            int found = 0;
            while (rule.find()) {
                found++;
            }
            assertThat(found).as("rules for .tag-" + color.name().toLowerCase(Locale.ROOT) + " (light and dark)").isEqualTo(2);
        }
    }

    @Test
    void everyStyleInTheStylesheetIsAColorTheCodeKnows() throws IOException {
        String css = Files.readString(STYLESHEET);
        Matcher rule = Pattern.compile("\\.tag-([a-z]+)\\s*\\{").matcher(css);
        Set<String> styled = new TreeSet<>();
        while (rule.find()) {
            styled.add(rule.group(1).toUpperCase(Locale.ROOT));
        }
        assertThat(styled).isEqualTo(names());
    }

    @Test
    void theDatabaseRuleAllowsExactlyTheseColorsForDoorsAndItemTypes() throws IOException {
        Matcher check = Pattern.compile("CHECK \\(color IN \\(([^)]*)\\)\\)").matcher(Files.readString(MIGRATION));
        List<Set<String>> allowed = new ArrayList<>();
        while (check.find()) {
            Set<String> values = new TreeSet<>();
            Matcher name = Pattern.compile("'([A-Z]+)'").matcher(check.group(1));
            while (name.find()) {
                values.add(name.group(1));
            }
            allowed.add(values);
        }
        assertThat(allowed).as("one CHECK rule for doors and one for item types").hasSize(2);
        assertThat(allowed).allSatisfy(values -> assertThat(values).isEqualTo(names()));
    }

    @Test
    void everyListWithColorsHandsOutTheWholePaletteExactlyOnce() {
        for (LookupKind kind : LookupKind.values()) {
            if (kind.hasColor()) {
                assertThat(kind.colorOrder()).as(kind.title()).containsExactlyInAnyOrder(TagColor.values());
            } else {
                assertThat(kind.colorOrder()).as(kind.title()).isEmpty();
            }
        }
        assertThat(LookupKind.DOOR.hasColor()).isTrue();
        assertThat(LookupKind.ITEM_TYPE.hasColor()).isTrue();
        assertThat(LookupKind.CARRIER.hasColor()).isFalse();
    }

    @Test
    void theFirstTwoDoorsUseColorsNoStartingItemTypeUses() {
        List<TagColor> firstTwoDoors = LookupKind.DOOR.colorOrder().subList(0, 2);
        assertThat(firstTwoDoors).doesNotContainAnyElementsOf(LookupService.DEFAULT_ITEM_TYPE_COLORS.values());
    }

    @Test
    void everyStartingItemTypeHasADistinctColor() {
        assertThat(LookupService.DEFAULT_ITEM_TYPE_COLORS.keySet()).containsExactlyInAnyOrderElementsOf(LookupService.DEFAULT_ITEM_TYPES);
        assertThat(LookupService.DEFAULT_ITEM_TYPE_COLORS.values()).doesNotHaveDuplicates();
    }

    @Test
    void parsingAcceptsAPaletteNameInAnyCaseAndNothingElse() {
        assertThat(TagColor.parse("blue")).isEqualTo(TagColor.BLUE);
        assertThat(TagColor.parse("  Gold ")).isEqualTo(TagColor.GOLD);
        for (String bad : new String[] {"red", "#fff", "blue;", "", " ", null}) {
            assertThatThrownBy(() -> TagColor.parse(bad)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Choose a color from the list.");
        }
    }

    @Test
    void redIsNotInThePaletteBecauseRedMeansAnErrorInThisApp() {
        assertThat(names()).doesNotContain("RED");
    }
}
