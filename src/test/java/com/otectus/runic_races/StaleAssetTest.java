package com.otectus.runic_races;

import com.otectus.runic_races.race.RaceRegistry;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Inverse of {@code RaceDataParityTest}: instead of "every race has its assets",
 * this asserts "every asset belongs to a race/registry" so renamed or removed
 * races can't leave orphaned files behind. Data is generator-authored
 * (tools/*.py) and drifts, so this runs as a test rather than a one-off audit.
 */
class StaleAssetTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/runic_races");
    private static final Path POWERS = Path.of("src/main/resources/data/runic_races/powers");
    private static final Path ICON_REGISTRY_SRC =
            Path.of("src/main/java/com/otectus/runic_races/client/AbilityIconRegistry.java");
    private static final Path WING_TYPE_SRC =
            Path.of("src/main/java/com/otectus/runic_races/client/render/WingType.java");

    private static final Pattern COOLDOWN_LITERAL = Pattern.compile("\"([a-z_]+/[a-z_]+)_cooldown_timer\"");

    /** Generator-source textures intentionally kept without a direct WingType reference. */
    private static final Set<String> ENTITY_TEXTURE_ALLOWLIST =
            Set.of("drake_wings.png", "pixie_wings_base.png", "wyvern_wings_base.png");

    /** Item assets that are not race icons: the Heritage Orb (1.7.3). */
    private static final Set<String> NON_RACE_ITEMS = Set.of("heritage_orb");

    @Test
    void everyItemTextureAndModelBelongsToARace() throws IOException {
        Set<String> races = RaceRegistry.allRaceNames();
        List<String> problems = new ArrayList<>();

        try (Stream<Path> stream = Files.list(ASSETS.resolve("textures/item"))) {
            for (Path png : stream.sorted().toList()) {
                String stem = png.getFileName().toString().replace(".png", "");
                if (!races.contains(stem) && !NON_RACE_ITEMS.contains(stem)) {
                    problems.add("Stale race icon texture: " + png);
                }
            }
        }
        try (Stream<Path> stream = Files.list(ASSETS.resolve("models/item"))) {
            for (Path model : stream.sorted().toList()) {
                String stem = model.getFileName().toString().replace("_icon.json", "");
                if (NON_RACE_ITEMS.contains(model.getFileName().toString().replace(".json", ""))) continue;
                if (!races.contains(stem)) {
                    problems.add("Stale race icon model: " + model);
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyAbilityHasIts64PixelHudTexture() throws IOException {
        Set<String> expected = new TreeSet<>();
        Matcher m = COOLDOWN_LITERAL.matcher(Files.readString(ICON_REGISTRY_SRC));
        while (m.find()) {
            expected.add("textures/gui/ability/" + m.group(1) + ".png");
        }

        List<String> problems = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(ASSETS.resolve("textures/gui/ability"))) {
            for (Path png : stream.filter(p -> p.toString().endsWith(".png")).sorted().toList()) {
                String relative = ASSETS.relativize(png).toString().replace('\\', '/');
                if (!expected.remove(relative)) {
                    problems.add("Stale ability HUD texture (no AbilityIconRegistry reference): " + png);
                }
                var image = ImageIO.read(png.toFile());
                if (image == null || image.getWidth() != 64 || image.getHeight() != 64) {
                    problems.add("Expected a 64x64 ability texture: " + relative);
                }
            }
        }
        expected.forEach(path -> problems.add("Missing ability texture: " + path));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyEntityTextureIsReferencedByAWingType() throws IOException {
        String wingTypeSource = Files.readString(WING_TYPE_SRC);
        List<String> problems = new ArrayList<>();
        try (Stream<Path> stream = Files.list(ASSETS.resolve("textures/entity"))) {
            for (Path png : stream.sorted().toList()) {
                String name = png.getFileName().toString();
                if (ENTITY_TEXTURE_ALLOWLIST.contains(name)) continue;
                if (!wingTypeSource.contains("textures/entity/" + name)) {
                    problems.add("Stale entity texture (no WingType reference): " + png);
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyOverlayTextureIsReferencedByTheScreenCueRenderer() throws IOException {
        String rendererSource = Files.readString(
                Path.of("src/main/java/com/otectus/runic_races/client/presentation/ScreenCueRenderer.java"));
        List<String> problems = new ArrayList<>();
        try (Stream<Path> stream = Files.list(ASSETS.resolve("textures/gui/overlay"))) {
            for (Path png : stream.sorted().toList()) {
                if (!rendererSource.contains("textures/gui/overlay/" + png.getFileName())) {
                    problems.add("Stale overlay texture (no ScreenCueRenderer reference): " + png);
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void runeTexturesMatchRaceStateFlagsExactly() throws IOException {
        Set<String> expected = new TreeSet<>();
        for (com.otectus.runic_races.common.state.RaceStateFlags flag :
                com.otectus.runic_races.common.state.RaceStateFlags.values()) {
            expected.add(flag.name().toLowerCase(java.util.Locale.ROOT) + ".png");
        }
        Set<String> onDisk = new TreeSet<>();
        try (Stream<Path> stream = Files.list(ASSETS.resolve("textures/gui/rune"))) {
            stream.sorted().forEach(p -> onDisk.add(p.getFileName().toString()));
        }
        List<String> problems = new ArrayList<>();
        for (String name : expected) {
            if (!onDisk.contains(name)) {
                problems.add("Missing rune texture for flag: " + name + " (run tools/generate_state_runes.py?)");
            }
        }
        for (String name : onDisk) {
            if (!expected.contains(name)) {
                problems.add("Stale rune texture (no RaceStateFlags constant): " + name);
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyPowersDirectoryBelongsToARace() throws IOException {
        Set<String> races = RaceRegistry.allRaceNames();
        List<String> problems = new ArrayList<>();
        try (Stream<Path> stream = Files.list(POWERS)) {
            for (Path dir : stream.sorted().toList()) {
                if (!Files.isDirectory(dir)) continue;
                if (!races.contains(dir.getFileName().toString())) {
                    problems.add("Stale powers directory (unknown race): " + dir);
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
