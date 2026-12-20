package com.otectus.runic_races.flight;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.registry.ModSounds;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import io.github.edwinmindcraft.apoli.common.power.ElytraFlightPower;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Per-race flight parameters and authoritative innate-wing ownership checks (RR-016).
 *
 * <p>Sounds are held as lazy suppliers: the enum's static init must stay free of MC
 * registry bootstrap (unit tests load this class directly), and ModSounds entries are
 * DeferredRegister objects that only resolve after registration.
 */
public enum FlightConfig {
    ZEPHYR("zephyr", 0.30, 40, 1, "zephyr/airborne_essence_flap_cooldown_timer",
            () -> ModSounds.WINGS_FLAP_SMALL.get(), 0.2f, 1.6f, "The current lifts you."),
    SPRITE("sprite",
            0.3, 30, 1,
            "sprite/gossamer_wings_flap_cooldown_timer",
            () -> ModSounds.WINGS_FLAP_SMALL.get(), 0.2f, 2.0f,
            "Your gossamer wings flutter!"),
    FAERIE("faerie",
            0.32, 30, 1,
            "faerie/pixie_flight_flap_cooldown_timer",
            () -> ModSounds.WINGS_FLAP_SMALL.get(), 0.2f, 1.8f,
            "Your pixie wings shimmer and lift!"),
    AVIAN("avian",
            0.45, 35, 1,
            "avian/skyborne_flap_cooldown_timer",
            () -> ModSounds.WINGS_FLAP_FEATHER.get(), 0.3f, 1.4f,
            "You beat your wings and rise!"),
    WIND_WYRM("wind_wyrm",
            0.7, 50, 2,
            "wind_wyrm/skylord_flap_cooldown_timer",
            () -> ModSounds.WINGS_FLAP_LARGE.get(), 0.5f, 1.2f,
            "Your wings ride the gale!");

    /** Authoritative RR innate flight child power IDs for all 10 gliding races (5 flappers + 5 gliders). */
    public static final Map<String, ResourceLocation> INNATE_GLIDE_POWERS = Map.ofEntries(
            Map.entry("avian", new ResourceLocation(RunicRacesMod.MOD_ID, "avian/skyborne_elytra_flight")),
            Map.entry("faerie", new ResourceLocation(RunicRacesMod.MOD_ID, "faerie/pixie_flight_elytra_flight")),
            Map.entry("sprite", new ResourceLocation(RunicRacesMod.MOD_ID, "sprite/gossamer_wings_elytra_flight")),
            Map.entry("zephyr", new ResourceLocation(RunicRacesMod.MOD_ID, "zephyr/airborne_essence_elytra_flight")),
            Map.entry("wind_wyrm", new ResourceLocation(RunicRacesMod.MOD_ID, "wind_wyrm/skylord_elytra_flight")),
            Map.entry("fire_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "fire_drake/emberscale_hide_elytra_flight")),
            Map.entry("ice_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "ice_drake/rimescale_hide_elytra_flight")),
            Map.entry("terra_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "terra_drake/stonescale_hide_elytra_flight")),
            Map.entry("volt_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "volt_drake/stormscale_hide_elytra_flight")),
            Map.entry("wyvernkin", new ResourceLocation(RunicRacesMod.MOD_ID, "wyvernkin/lean_wings_elytra_flight"))
    );

    private final String raceName;
    private final double flapVelocityY;
    private final int cooldownTicks;
    private final int flapFeatherCost;
    private final ResourceLocation cooldownResource;
    private final Supplier<SoundEvent> flapSound;
    private final float flapVolume;
    private final float flapPitch;
    private final String flapMessage;

    FlightConfig(String raceName, double flapVelocityY, int cooldownTicks, int flapFeatherCost,
                 String cooldownResourcePath, Supplier<SoundEvent> flapSound, float flapVolume, float flapPitch,
                 String flapMessage) {
        this.raceName = raceName;
        this.flapVelocityY = flapVelocityY;
        this.cooldownTicks = cooldownTicks;
        this.flapFeatherCost = flapFeatherCost;
        this.cooldownResource = new ResourceLocation(RunicRacesMod.MOD_ID, cooldownResourcePath);
        this.flapSound = flapSound;
        this.flapVolume = flapVolume;
        this.flapPitch = flapPitch;
        this.flapMessage = flapMessage;
    }

    public String getRaceName() { return raceName; }
    public double getFlapVelocityY() { return flapVelocityY; }
    public int getCooldownTicks() { return cooldownTicks; }
    public int getFlapFeatherCost() { return flapFeatherCost; }
    public ResourceLocation getCooldownResource() { return cooldownResource; }
    public SoundEvent getFlapSound() { return flapSound.get(); }
    public float getFlapVolume() { return flapVolume; }
    public float getFlapPitch() { return flapPitch; }
    public String getFlapMessage() { return flapMessage; }

    public static Optional<FlightConfig> forRace(String raceName) {
        if (raceName == null) return Optional.empty();
        for (FlightConfig config : values()) {
            if (config.raceName.equals(raceName)) {
                return Optional.of(config);
            }
        }
        return Optional.empty();
    }

    public static Optional<ResourceLocation> innateFlightPowerId(String raceName) {
        return raceName == null ? Optional.empty() : Optional.ofNullable(INNATE_GLIDE_POWERS.get(raceName));
    }

    /**
     * True iff the player owns and has an active RR-namespaced innate {@link ElytraFlightPower}
     * for their current race AND is not wearing vanilla chestplate Elytra (equipment precedence).
     */
    public static boolean hasActiveRacialWings(Player player) {
        if (player == null) return false;
        if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return false;
        String race = (player instanceof ServerPlayer ? RaceHelper.getRaceNameFresh(player) : RaceHelper.getRaceName(player))
                .orElse(null);
        ResourceLocation powerId = race == null ? null : INNATE_GLIDE_POWERS.get(race);
        if (powerId == null || !RunicRacesMod.MOD_ID.equals(powerId.getNamespace())) return false;

        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container == null || !container.hasPower(powerId)) return false;
        var holder = container.getPower(powerId);
        if (holder == null || !holder.isBound()) return false;
        Object factory = holder.value().getFactory();
        return factory instanceof ElytraFlightPower && holder.value().isActive(player);
    }

    /**
     * Shared flight-control eligibility guard for server handlers and client input (RR-016).
     * Blocks dead, spectator, sleeping, mounted, swimming/in-water, withdrawn, and equipped-elytra cases.
     */
    public static boolean canUseRacialFlightControls(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.isSleeping()
                || player.isPassenger() || player.isInWater() || player.isSwimming()) {
            return false;
        }
        if (player instanceof ServerPlayer sp && AbilityService.withdrawn(sp)) {
            return false;
        }
        return hasActiveRacialWings(player);
    }
}
