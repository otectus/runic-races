package com.otectus.runic_races;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the graceful-degradation and transactional payment contract (RR-009):
 * <ul>
 *   <li>Raw {@code has_mana}/{@code has_stamina} conditions must never block an activation
 *       condition without a {@code resource_available} bypass.</li>
 *   <li>Shipped paid primaries must use transactional {@code runic_races:paid_cast} rather than
 *       separate unchecked {@code consume_mana}/{@code consume_stamina} steps.</li>
 * </ul>
 */
class ResourceGateLintTest {

    private static final Path POWERS = Path.of("src/main/resources/data/runic_races/powers");

    private static final Pattern GATE_IN_CONDITION =
            Pattern.compile("\"condition\"\\s*:((?:(?!\"entity_action\"|\"if_action\").)*?runic_races:(has_mana|has_stamina))",
                    Pattern.DOTALL);

    @Test
    void resourceGatesNeverBlockActivationConditions() throws IOException {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.walk(POWERS)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                String json = Files.readString(file);
                Matcher m = GATE_IN_CONDITION.matcher(json);
                while (m.find()) {
                    if (m.group(1).contains("resource_available")) continue;
                    problems.add(POWERS.relativize(file) + ": " + m.group(2)
                            + " inside a condition block without a resource_available bypass.");
                }
                if (json.contains("runic_races:has_mana") && !json.contains("runic_races:resource_available")) {
                    problems.add(POWERS.relativize(file)
                            + ": uses has_mana without a resource_available guard anywhere in the file.");
                }
                if (json.contains("runic_races:has_stamina") && !json.contains("runic_races:resource_available")) {
                    problems.add(POWERS.relativize(file)
                            + ": uses has_stamina without a resource_available guard anywhere in the file.");
                }
                if (json.contains("runic_races:consume_mana") || json.contains("runic_races:consume_stamina")) {
                    problems.add(POWERS.relativize(file)
                            + ": stock paid primary must use transactional runic_races:paid_cast instead of unchecked consume_*");
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
