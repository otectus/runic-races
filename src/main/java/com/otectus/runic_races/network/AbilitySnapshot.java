package com.otectus.runic_races.network;

import com.otectus.runic_races.ability.*;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Small owner-only state packet; never synchronizes the full Apoli container on cooldown ticks. */
public record AbilitySnapshot(String race, int cooldown, int maximum, int activeTicks, int charges,
                              float guard, String state, int targetId, boolean dry, boolean cold, boolean sunlight) {

    public static AbilitySnapshot empty() {
        return new AbilitySnapshot("", 0, 0, 0, 0, 0, "", -1, false, false, false);
    }

    public static AbilitySnapshot of(ServerPlayer p, AbilityService.Session s) {
        long now = AbilityService.now(p);
        WardLedger ward = AbilityService.existingWards(p);
        WardLedger.Ward strongestWard = ward == null ? null : ward.strongest(now);

        if (s == null || s.tuning == null) {
            // Non-service (JSON-driven) recipients still see accepted allied wards and expiration (RR-011).
            if (strongestWard != null && strongestWard.remaining() > 0) {
                String currentRace = RaceHelper.getRaceName(p).orElse("");
                return new AbilitySnapshot(
                        currentRace, 0, 0,
                        (int) Math.max(0, strongestWard.expires() - now),
                        0, strongestWard.remaining(), "ward", -1, false, false, false);
            }
            return empty();
        }

        AbilityTuning t = s.tuning;
        AbilityKind kind = t.kind();
        boolean active = s.live(now);

        float guard = 0f;
        String state = "";
        int activeTicks = active ? (int) Math.max(0, s.until - now) : 0;
        int charges = s.charges;

        if (active) {
            switch (kind) {
                case CHELON -> {
                    // Show Shellfast's own budget independently from an allied Dawnward (RR-011).
                    state = "shell";
                    guard = ward == null ? 0f : ward.remaining(WardLedger.Kind.SHELL, now);
                }
                case CRYSTAL_ONE -> {
                    state = "counter";
                    guard = ward == null ? 0f : ward.remaining(WardLedger.Kind.PRISM, now);
                }
                case AURORAN -> {
                    state = "ward";
                    guard = ward == null ? 0f : ward.remaining(WardLedger.Kind.DAWN, now);
                }
                case SCALEHEIR -> {
                    state = "ward";
                    guard = ward == null ? 0f : ward.remaining(WardLedger.Kind.DOMINION, now);
                }
                case RETURNED -> {
                    // Distinguish active pursuit with unconsumed strike vs pursuit after strike consumed (RR-011).
                    state = s.prepared ? "pursuit_ready" : "pursuit";
                }
                case ASTRAL_ELF -> state = s.anchor != null ? "anchor" : "";
                case MOSS_ONE -> state = s.field != null ? "respite" : "";
                case COLOSSAN, GROVE_ELF, SAURIAN -> state = s.prepared ? "prepared" : "";
                case NIGHTBORN -> state = "hunt";
                case WAILER -> state = "windup";
                case MOUNTAIN_ONE -> state = "quarry";
                case TIDE_ELF, BOVINE, ZEPHYR, WYVERNKIN -> state = "moving";
            }
            // If an active non-ward kit also carries an allied ward and has no state yet, surface the ward.
            if (state.isEmpty() && strongestWard != null && strongestWard.remaining() > 0) {
                state = "ward";
                guard = strongestWard.remaining();
                activeTicks = (int) Math.max(0, strongestWard.expires() - now);
            }
        } else if (strongestWard != null && strongestWard.remaining() > 0) {
            state = "ward";
            guard = strongestWard.remaining();
            activeTicks = (int) Math.max(0, strongestWard.expires() - now);
            charges = 0;
        }

        var target = AbilityService.entity(p, s.target);
        return new AbilitySnapshot(kind.race(), s.cooldowns.getOrDefault(kind, 0), t.cooldownTicks(),
                activeTicks, charges, guard, state,
                target == null ? -1 : target.getId(), s.dry, s.cold, s.inSun);
    }

    public static void encode(AbilitySnapshot p, FriendlyByteBuf b) {
        b.writeUtf(p.race, 32); b.writeVarInt(p.cooldown); b.writeVarInt(p.maximum); b.writeVarInt(p.activeTicks);
        b.writeVarInt(p.charges); b.writeFloat(p.guard); b.writeUtf(p.state, 24); b.writeInt(p.targetId);
        b.writeBoolean(p.dry); b.writeBoolean(p.cold); b.writeBoolean(p.sunlight);
    }

    public static AbilitySnapshot decode(FriendlyByteBuf b) {
        return new AbilitySnapshot(b.readUtf(32), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readUtf(24), b.readInt(), b.readBoolean(), b.readBoolean(), b.readBoolean());
    }

    public static void handle(AbilitySnapshot p, Supplier<NetworkEvent.Context> c) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.receive(p));
        c.get().setPacketHandled(true);
    }

    private static final class Client {
        static void receive(AbilitySnapshot p) { com.otectus.runic_races.client.ExpansionClient.receive(p); }
    }
}
