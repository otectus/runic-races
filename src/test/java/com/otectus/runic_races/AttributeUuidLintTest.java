package com.otectus.runic_races;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.runic_races.power.PowerModifierUuids;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Datapack-facing power factories must derive their attribute-modifier UUIDs from
 * the power's configuration ({@code UUID.nameUUIDFromBytes}) rather than fixed
 * {@code UUID.fromString} constants, and distinct co-resident configurations on the
 * same race must never collide on derived modifier UUIDs (RR-025).
 */
class AttributeUuidLintTest {

    private static final Path POWER_SRC = Path.of("src/main/java/com/otectus/runic_races/power");
    private static final Path POWERS_DATA = Path.of("src/main/resources/data/runic_races/powers");

    @Test
    void powerFactoriesDeriveModifierUuidsFromConfig() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(POWER_SRC)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (source.contains("UUID.fromString(")) {
                    offenders.add(file.getFileName()
                            + " uses a fixed modifier UUID — derive it from the power config"
                            + " (UUID.nameUUIDFromBytes) so stacked powers don't collide");
                }
            }
        }
        assertTrue(offenders.isEmpty(), String.join("\n", offenders));
    }

    @Test
    void generatedBiomeAndScalingPowersHaveCollisionFreeUuidsPerRace() throws IOException {
        List<String> problems = new ArrayList<>();
        int biomeCount = 0;
        int scalingCount = 0;

        try (Stream<Path> raceDirs = Files.list(POWERS_DATA)) {
            for (Path raceDir : raceDirs.filter(Files::isDirectory).sorted().toList()) {
                Map<UUID, String> seenInRace = new HashMap<>();
                try (Stream<Path> powerFiles = Files.list(raceDir)) {
                    for (Path file : powerFiles.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                        JsonElement root = JsonParser.parseString(Files.readString(file));
                        List<JsonObject> objects = new ArrayList<>();
                        collectObjects(root, objects);
                        for (JsonObject obj : objects) {
                            String type = obj.has("type") && obj.get("type").isJsonPrimitive()
                                    ? obj.get("type").getAsString() : "";
                            if ("runic_races:biome_affinity".equals(type)) {
                                biomeCount++;
                                Optional<String> home = optStr(obj, "home_biome_tag");
                                Optional<String> hostile = optStr(obj, "hostile_biome_tag");
                                double sb = optDbl(obj, "speed_bonus");
                                double db = optDbl(obj, "damage_bonus");
                                double sp = optDbl(obj, "speed_penalty");
                                double dp = optDbl(obj, "damage_penalty");
                                double asb = optDbl(obj, "attack_speed_bonus");
                                double ab = optDbl(obj, "armor_bonus");
                                for (String role : List.of("home_speed", "home_damage", "home_attack_speed",
                                        "home_armor", "hostile_speed", "hostile_damage")) {
                                    UUID uuid = PowerModifierUuids.biomeUuid(
                                            role, home, hostile, sb, db, sp, dp, asb, ab);
                                    String label = file.getFileName() + ":" + home.orElse("") + "/" + role;
                                    String prev = seenInRace.putIfAbsent(uuid, label);
                                    if (prev != null) {
                                        problems.add(raceDir.getFileName() + ": UUID collision " + uuid
                                                + " between " + prev + " and " + label);
                                    }
                                }
                            } else if ("runic_races:scaling_attribute".equals(type)) {
                                scalingCount++;
                                String attr = obj.get("attribute").getAsString();
                                double day = optDbl(obj, "day_value");
                                double night = optDbl(obj, "night_value");
                                String op = obj.has("operation") ? obj.get("operation").getAsString() : "multiply_total";
                                UUID uuid = PowerModifierUuids.scalingUuid(attr, day, night, op);
                                String label = file.getFileName() + ":scaling:" + attr;
                                String prev = seenInRace.putIfAbsent(uuid, label);
                                if (prev != null) {
                                    problems.add(raceDir.getFileName() + ": UUID collision " + uuid
                                            + " between " + prev + " and " + label);
                                }
                            }
                        }
                    }
                }
            }
        }

        assertTrue(biomeCount > 0, "Expected generated biome_affinity powers");
        assertTrue(scalingCount > 0, "Expected generated scaling_attribute powers");
        assertTrue(problems.isEmpty(), "Derived modifier UUID collisions:\n" + String.join("\n", problems));

        // Verify legacy roles preserve historical UUID byte stability while extended roles stay distinct.
        UUID legacy = PowerModifierUuids.biomeUuid("home_speed", Optional.of("forge:is_cold"),
                Optional.empty(), 0.06, 0.05, 0.0, 0.0, 0.0, 0.0);
        UUID legacyWithExt = PowerModifierUuids.biomeUuid("home_speed", Optional.of("forge:is_cold"),
                Optional.empty(), 0.06, 0.05, 0.0, 0.0, 0.08, 1.0);
        assertEquals(legacy, legacyWithExt, "Legacy role UUID seed must remain byte-stable");
    }

    private static Optional<String> optStr(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive()
                ? Optional.of(obj.get(key).getAsString()) : Optional.empty();
    }

    private static double optDbl(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsDouble() : 0.0;
    }

    private static void collectObjects(JsonElement el, List<JsonObject> out) {
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            out.add(obj);
            for (var entry : obj.entrySet()) collectObjects(entry.getValue(), out);
        } else if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) collectObjects(child, out);
        }
    }
}
