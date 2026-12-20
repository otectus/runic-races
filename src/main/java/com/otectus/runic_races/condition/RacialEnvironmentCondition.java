package com.otectus.runic_races.condition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.ability.RacialEnvironment;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityCondition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;

/** Shared server/datapack environment condition (RR-017). */
public final class RacialEnvironmentCondition extends EntityCondition<RacialEnvironmentCondition.Configuration> {
    private static final Set<String> PREDICATES = Set.of("night", "low_light", "wet", "deep_underground", "sunlight");

    public record Configuration(String predicate) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.comapFlatMap(
                        s -> PREDICATES.contains(s)
                                ? DataResult.success(s)
                                : DataResult.error(() -> "Unknown racial environment predicate: " + s),
                        s -> s
                ).fieldOf("predicate").forGetter(Configuration::predicate)
        ).apply(i, Configuration::new));
    }

    public RacialEnvironmentCondition() {
        super(Configuration.CODEC);
    }

    @Override
    public boolean check(Configuration config, Entity entity) {
        if (!(entity instanceof LivingEntity living)) return false;
        return switch (config.predicate()) {
            case "night" -> RacialEnvironment.night(living);
            case "low_light" -> RacialEnvironment.lowLight(living);
            case "wet" -> RacialEnvironment.wet(living);
            case "deep_underground" -> RacialEnvironment.deepUnderground(living);
            case "sunlight" -> RacialEnvironment.sunlight(living);
            default -> false;
        };
    }
}
