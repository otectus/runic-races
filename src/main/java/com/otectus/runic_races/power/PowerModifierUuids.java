package com.otectus.runic_races.power;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure, Apoli/Minecraft-free modifier UUID derivation helpers shared by runtime
 * {@link BiomeAffinityPower}/{@link ScalingAttributePower} and JUnit lint tests (RR-025).
 * Seed formats are byte-for-byte stable for existing saves.
 */
public final class PowerModifierUuids {

    private PowerModifierUuids() {}

    public static UUID biomeUuid(String role, Optional<String> homeBiomeTag, Optional<String> hostileBiomeTag,
                                 double speedBonus, double damageBonus, double speedPenalty, double damagePenalty,
                                 double attackSpeedBonus, double armorBonus) {
        if ("home_attack_speed".equals(role) || "home_armor".equals(role)) {
            String key = "runic_races:biome_affinity:" + role
                    + ":" + homeBiomeTag.orElse("") + ":" + hostileBiomeTag.orElse("")
                    + ":" + speedBonus + ":" + damageBonus + ":" + speedPenalty + ":" + damagePenalty
                    + ":" + attackSpeedBonus + ":" + armorBonus;
            return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        }
        String key = "runic_races:biome_affinity:" + role
                + ":" + homeBiomeTag.orElse("") + ":" + hostileBiomeTag.orElse("")
                + ":" + speedBonus + ":" + damageBonus + ":" + speedPenalty + ":" + damagePenalty;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    public static UUID scalingUuid(String attribute, double dayValue, double nightValue, String operation) {
        String key = "runic_races:scaling:" + attribute + ":" + operation
                + ":" + dayValue + ":" + nightValue;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }
}
