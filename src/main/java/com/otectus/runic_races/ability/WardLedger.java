package com.otectus.runic_races.ability;

import java.util.*;

/** Pure finite-budget policy, independent of the engine's damage event order. */
public final class WardLedger {
    public enum Kind { DAWN, PRISM, SHELL, DOMINION }
    public enum OfferResult { ACCEPTED, REPLACED, IGNORED }
    public record Ward(Kind kind, UUID owner, long expires, float remaining, float fraction) {}
    public record Prevention(Ward ward, float amount) {}

    private final EnumMap<Kind, Ward> wards = new EnumMap<>(Kind.class);

    public OfferResult offer(Ward incoming, long now) {
        expire(now);
        Ward existing = wards.get(incoming.kind());
        if (existing == null) {
            wards.put(incoming.kind(), incoming);
            return OfferResult.ACCEPTED;
        }
        // Same family replaces only for a stronger remaining budget; ties retain the later expiry.
        if (incoming.remaining() > existing.remaining()
                || (incoming.remaining() == existing.remaining() && incoming.expires() > existing.expires())) {
            wards.put(incoming.kind(), incoming);
            return OfferResult.REPLACED;
        }
        return OfferResult.IGNORED;
    }

    public Optional<Prevention> select(float damage, long now, java.util.function.Predicate<Kind> eligible) {
        expire(now);
        if (!Float.isFinite(damage) || damage <= 0) return Optional.empty();
        Prevention best = null;
        for (Ward w : wards.values()) {
            if (!eligible.test(w.kind())) continue;
            float prevent = Math.min(w.remaining(), damage * w.fraction());
            if (prevent > 0 && (best == null || prevent > best.amount())) best = new Prevention(w, prevent);
        }
        return Optional.ofNullable(best);
    }

    public void consume(Prevention prevention) {
        Ward w = prevention.ward();
        if (wards.get(w.kind()) != w) return;
        float remaining = Math.max(0, w.remaining() - prevention.amount());
        if (remaining <= 0 || w.kind() == Kind.PRISM) wards.remove(w.kind());
        else wards.put(w.kind(), new Ward(w.kind(), w.owner(), w.expires(), remaining, w.fraction()));
    }

    public boolean expire(long now) {
        return wards.values().removeIf(w -> w.expires() <= now);
    }

    public void remove(Kind kind) { wards.remove(kind); }

    public boolean removeOwner(UUID owner) {
        return wards.values().removeIf(w -> w.owner().equals(owner));
    }

    public Ward ward(Kind kind) {
        return wards.get(kind);
    }

    public float remaining(Kind kind) {
        Ward w = wards.get(kind);
        return w == null ? 0 : w.remaining();
    }

    public float remaining(Kind kind, long now) {
        Ward w = wards.get(kind);
        return (w == null || w.expires() <= now) ? 0 : w.remaining();
    }

    public Ward strongest(long now) {
        Ward best = null;
        for (Ward w : wards.values()) {
            if (w.expires() <= now) continue;
            if (best == null || w.remaining() > best.remaining()
                    || (w.remaining() == best.remaining() && w.expires() > best.expires())) {
                best = w;
            }
        }
        return best;
    }

    public boolean isEmpty() { return wards.isEmpty(); }
    public void clear() { wards.clear(); }
}
