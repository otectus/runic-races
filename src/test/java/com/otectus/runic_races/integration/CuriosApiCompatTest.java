package com.otectus.runic_races.integration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The Curios slot grants must only call Curios members that every "curios" mod we meet provides.
 * Curios 5.x has {@code add/removeSlotModifier(String, UUID, ...)}; the Accessories compat layer
 * (mod id {@code curios}, version 7.4.0+1.20.1) only has the {@code ResourceLocation} overloads,
 * so calling the UUID form threw NoSuchMethodError on the server tick and crashed it whenever a
 * slot-granting race (every elf, dwarf, faeborne and undead) was chosen. The Multimap forms exist
 * in both and are what Curios' own single-slot overloads delegate to.
 */
class CuriosApiCompatTest {

    private static final Path SOURCE =
            Path.of("src/main/java/com/otectus/runic_races/integration/curios/CuriosIntegration.java");

    @Test
    void slotGrantsAvoidVersionSpecificSingleSlotOverloads() throws IOException {
        String source = Files.readString(SOURCE);
        assertFalse(Pattern.compile("\\.(addTransient|addPermanent|remove)SlotModifier\\s*\\(").matcher(source).find(),
                "Use the Multimap add/removeSlotModifiers forms; the single-slot overloads differ between Curios builds");
    }
}
