package com.argutus.crown;

import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.CharterMath;
import com.argutus.crown.model.CharterRec;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.DiscoveryRec;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.StructureSearchResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The §C12 charter engine: issuance, the discovery poll (QC3: public-API
 * structure query first — Chunk/World#getStructures with true bounding
 * boxes, identical on both variants — with the spec's locate-polling
 * baseline as the automatic fallback), rights (discount / exploitation
 * gating / first refusal through the Factions veto seam), the Frontier
 * Bounty Fund, trading, expiry, and survey prospects.
 *
 * §C0 law throughout: a charter is bought once and RIDDEN — no upkeep,
 * no check-ins; expiry is silent and simply ends the rights.
 */
public final class CharterEngine {
    private final CrownManager m;
    private final Set<String> queryBrokenWorlds = new HashSet<>();
    private final Set<String> spawnerBrokenAnchors = new HashSet<>(); // transient pacify evidence

    public CharterEngine(CrownManager m) { this.m = m; }

    private double cfg(String p, double d) { return m.cfgOf(p, d); }
    private int cfgI(String p, int d) { return m.cfgIOf(p, d); }
    private static long today() { return CrownManager.today(); }
    private static final long DAY_MS = 86_400_000L;

    public CharterMath.ClassSpec classSpec(String clazz) {
        return CharterMath.classSpec(clazz,
                new CharterMath.ClassSpec(cfg("charters.personal.fee", 75), cfgI("charters.personal.radius-chunks", 8), cfgI("charters.personal.days", 14)),
                new CharterMath.ClassSpec(cfg("charters.standard.fee", 400), cfgI("charters.standard.radius-chunks", 20), cfgI("charters.standard.days", 30)),
                new CharterMath.ClassSpec(cfg("charters.grand.fee", 1500), cfgI("charters.grand.radius-chunks", 40), cfgI("charters.grand.days", 60)));
    }

    // ---------------------------------------------------------- money rails (transfers only — fees burn into the fund ledger, payouts draw it down; the aggregate never grows)

    private Economy vault() {
        try {
            var reg = Bukkit.getServicesManager().getRegistration(Economy.class);
            return reg == null ? null : reg.getProvider();
        } catch (RuntimeException e) { return null; }
    }

    private boolean chargePlayer(UUID player, double amount) {
        if (amount <= 0) return true;
        Economy v = vault();
        var off = Bukkit.getOfflinePlayer(player);
        if (v == null || !v.has(off, amount)) return false;
        return v.withdrawPlayer(off, amount).transactionSuccess();
    }

    private boolean payPlayer(UUID player, double amount) {
        if (amount <= 0) return true;
        Economy v = vault();
        if (v == null) return false;
        return v.depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }

    /** Pay a charter holder through its own rail: faction treasury, or the personal holder's purse. */
    private boolean payHolder(CharterRec c, double amount) {
        if (amount <= 0) return true;
        if ("PLAYER".equals(c.holderKind)) return payPlayer(c.holderPlayer, amount);
        if (c.holderFaction != null) return m.factions().treasuryDeposit(c.holderFaction, amount);
        if (c.holderPlayer != null) return payPlayer(c.holderPlayer, amount);
        return false;
    }

    public String holderDisplay(CharterRec c) {
        return switch (c.holderKind) {
            case "PLAYER" -> {
                var off = Bukkit.getOfflinePlayer(c.holderPlayer);
                yield off.getName() == null ? "a lone explorer" : off.getName();
            }
            case "COMPANY" -> "company " + c.holderCompany;
            default -> m.nameOf(c.holderFaction);
        };
    }

    /** Is this player on the holder's side of this charter (personal holder / faction member / company home-faction member or issuing officer)? */
    public boolean holderSide(Player p, CharterRec c) {
        if (p == null || c == null) return false;
        if (p.getUniqueId().equals(c.holderPlayer)) return true;
        if (c.holderFaction != null && m.factions().available()) {
            var f = m.factions().factionOf(p.getUniqueId());
            if (f != null && f.id().equals(c.holderFaction)) return true;
        }
        return false;
    }

    private boolean leaderOf(Player p, UUID factionId) {
        var f = m.factions().byId(factionId);
        return f != null && p.getUniqueId().equals(f.leader());
    }

    // ---------------------------------------------------------- issuance (§C12.2)

    private String grandConflict(String world, int cx, int cz, int radius) {
        for (CharterRec c : m.data().charters) {
            if (!"GRAND".equals(c.clazz) || !"ACTIVE".equals(c.state) || !c.world.equals(world)) continue;
            if (today() > c.expiryDay) continue;
            if (CharterMath.regionsOverlap(cx, cz, radius, c.centerCx, c.centerCz, c.radius))
                return "A GRAND charter (" + c.id + ", " + holderDisplay(c) + ") already rides that ground — Grand charters are exclusive (§C12.6).";
        }
        return null;
    }

    private CharterRec create(String clazz, String kind, UUID holderPlayer, UUID holderFaction, String company,
                              String world, int cx, int cz) {
        var spec = classSpec(clazz);
        CharterRec c = new CharterRec("CH-" + (++m.data().charterSeq), clazz, kind, holderPlayer, holderFaction,
                company, world, cx, cz, spec.radiusChunks(), today(), today() + spec.days(), m.data().charterSeq);
        m.data().charters.add(c);
        m.data().bountyFund += spec.fee(); // R17: fees feed the fund, and only fees ever do
        m.save();
        m.core().annals("CHARTER", "A " + clazz.toLowerCase() + " charter (" + c.id + ") is issued to "
                + holderDisplay(c) + " over " + world + " " + cx + "," + cz + " (radius " + spec.radiusChunks()
                + " chunks, " + spec.days() + " days). The frontier is public; its finds are not.");
        return c;
    }

    public String issuePersonal(Player p, String world, int cx, int cz) {
        for (CharterRec c : m.data().charters)
            if ("PERSONAL".equals(c.clazz) && "ACTIVE".equals(c.state) && p.getUniqueId().equals(c.holderPlayer) && today() <= c.expiryDay)
                return "You already ride a personal charter (" + c.id + ") — one active per player (§C12.1).";
        var spec = classSpec("PERSONAL");
        if (!chargePlayer(p.getUniqueId(), spec.fee()))
            return "A personal charter costs " + (int) spec.fee() + " — your purse cannot cover it.";
        CharterRec c = create("PERSONAL", "PLAYER", p.getUniqueId(), null, "", world, cx, cz);
        return "Charter " + c.id + " is yours: radius " + spec.radiusChunks() + " chunks around " + cx + "," + cz
                + " in " + world + ", until day " + c.expiryDay + ". Walk it. The frontier pays the walking.";
    }

    public String issueFaction(Player p, String clazz, String world, int cx, int cz) {
        var f = m.factions().factionOf(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!leaderOf(p, f.id())) return "Only your faction leader issues faction charters.";
        var spec = classSpec(clazz);
        if ("GRAND".equals(clazz)) {
            String conflict = grandConflict(world, cx, cz, spec.radiusChunks());
            if (conflict != null) return conflict;
        }
        if (!m.factions().treasuryWithdraw(f.id(), spec.fee()))
            return "A " + clazz.toLowerCase() + " charter costs " + (int) spec.fee() + " from the faction treasury.";
        CharterRec c = create(clazz, "FACTION", null, f.id(), "", world, cx, cz);
        return "Charter " + c.id + " issued to " + f.name() + ": radius " + spec.radiusChunks() + " chunks around "
                + cx + "," + cz + " in " + world + ", until day " + c.expiryDay + ".";
    }

    /**
     * Company charter under license (§C12.2): if the region touches any
     * faction's claims, the home faction's leader countersigns (the
     * issuer must BE that leader; the fee rides the home treasury).
     * Wholly outside every claim, Crown licenses directly (fee from the
     * issuing officer's purse). One active licensed charter per company.
     */
    public String issueCompany(Player p, String companyId, String world, int cx, int cz) {
        int max = cfgI("charters.company-license.max-active", 1);
        long active = m.data().charters.stream().filter(c -> "COMPANY".equals(c.holderKind)
                && companyId.equalsIgnoreCase(c.holderCompany) && "ACTIVE".equals(c.state) && today() <= c.expiryDay).count();
        if (active >= max) return "That company already holds its licensed charter (max " + max + " active, §C12.2).";
        var spec = classSpec("STANDARD");
        UUID touchedFaction = null;
        for (var f : m.factions().allFactions())
            for (String key : f.claims()) {
                String[] parts = key.split(":");
                if (parts.length != 3 || !parts[0].equals(world)) continue;
                try {
                    if (CharterMath.regionContains(cx, cz, spec.radiusChunks(),
                            Integer.parseInt(parts[1]), Integer.parseInt(parts[2]))) { touchedFaction = f.id(); break; }
                } catch (NumberFormatException ignored) {}
            }
        if (touchedFaction != null) {
            if (!leaderOf(p, touchedFaction))
                return "That region touches " + m.nameOf(touchedFaction) + "'s claims — its leader must countersign a company license (§C12.2).";
            if (!m.factions().treasuryWithdraw(touchedFaction, spec.fee()))
                return "The license fee (" + (int) spec.fee() + ") rides the home faction treasury, and it cannot cover it.";
            CharterRec c = create("STANDARD", "COMPANY", p.getUniqueId(), touchedFaction, companyId, world, cx, cz);
            return "Licensed charter " + c.id + " issued to company " + companyId + " (countersigned by "
                    + m.nameOf(touchedFaction) + "), until day " + c.expiryDay + ".";
        }
        if (!chargePlayer(p.getUniqueId(), spec.fee()))
            return "Crown licenses this frontier directly, but the fee (" + (int) spec.fee() + ") rides your purse and it cannot cover it.";
        CharterRec c = create("STANDARD", "COMPANY", p.getUniqueId(), null, companyId, world, cx, cz);
        return "Charter " + c.id + " licensed directly to company " + companyId + " — no lord on that frontier to ask — until day " + c.expiryDay + ".";
    }

    // ---------------------------------------------------------- renewal / trading / void (§C12.2, §C12.8)

    public String renew(Player p, String charterId) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        if ("VOIDED".equals(c.state) || "TRANSFERRED-OUT".equals(c.state)) return "That charter is gone; its rights ended with it.";
        if (!holderSide(p, c) && !"PLAYER".equals(c.holderKind)) {
            // faction/company charters renew by their leader/officer — holderSide already covers members; require leader for treasuries
            if (c.holderFaction == null || !leaderOf(p, c.holderFaction)) return "That charter is not yours to renew.";
        }
        if ("PLAYER".equals(c.holderKind) && !p.getUniqueId().equals(c.holderPlayer)) return "That charter is not yours to renew.";
        long grace = cfgI("charters.grace-days", 3);
        if ("EXPIRED".equals(c.state) && today() > c.expiryDay + grace) return "The grace period has lapsed — that charter is history. Issue a new one.";
        var spec = classSpec(c.clazz);
        double fee = CharterMath.renewalFee(spec.fee(), cfg("charters.renewal-factor", 0.75));
        boolean paid = "PLAYER".equals(c.holderKind) ? chargePlayer(p.getUniqueId(), fee)
                : c.holderFaction != null ? m.factions().treasuryWithdraw(c.holderFaction, fee)
                : chargePlayer(p.getUniqueId(), fee);
        if (!paid) return "Renewal costs " + (int) fee + " and the purse for it cannot cover it.";
        c.state = "ACTIVE";
        c.expiryDay = today() + spec.days();
        m.data().bountyFund += fee;
        m.factions().setCharterActive(c.id, true);
        m.save();
        return "Charter " + c.id + " renewed — fresh term until day " + c.expiryDay + ". Its discoveries ride on; its triumph is not re-counted.";
    }

    /** Sell a live charter to a PLAYER (personal instrument transfer, §C12.2). Price is free between the parties. */
    public String sellToPlayer(Player seller, String charterId, Player buyer, double price) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        if (!"ACTIVE".equals(c.state) || today() > c.expiryDay) return "Only a live charter can be sold.";
        if (!holderSide(seller, c)) return "That charter is not yours to sell.";
        if (price < 0) return "Price cannot be negative.";
        if (price > 0 && !chargePlayer(buyer.getUniqueId(), price)) return buyer.getName() + " cannot cover " + (int) price + ".";
        if (price > 0 && !payPlayer(seller.getUniqueId(), price)) { payPlayer(buyer.getUniqueId(), price); return "The payment rail failed — nothing moved."; }
        transferHolder(c, "PLAYER", buyer.getUniqueId(), null, "");
        m.core().annals("CHARTER", "Charter " + c.id + " is sold to " + buyer.getName()
                + " — holder and remaining term transfer; the Annals keep the finders' names.");
        m.save();
        return "Charter " + c.id + " sold to " + buyer.getName() + ". Discoveries already recorded stay credited to their finders; the rights ride with the instrument.";
    }

    /** Sell a live charter to a FACTION (treasury to treasury when the seller is a faction; else the seller's purse). */
    public String sellToFaction(Player seller, String charterId, UUID buyerFaction, double price) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        if (!"ACTIVE".equals(c.state) || today() > c.expiryDay) return "Only a live charter can be sold.";
        if (!holderSide(seller, c)) return "That charter is not yours to sell.";
        var bf = m.factions().byId(buyerFaction);
        if (bf == null) return "No such faction.";
        if (price > 0) {
            if (!m.factions().treasuryWithdraw(buyerFaction, price)) return bf.name() + "'s treasury cannot cover " + (int) price + ".";
            boolean paid = "PLAYER".equals(c.holderKind) ? payPlayer(seller.getUniqueId(), price)
                    : c.holderFaction != null && m.factions().treasuryDeposit(c.holderFaction, price);
            if (!paid) { m.factions().treasuryDeposit(buyerFaction, price); return "The payment rail failed — nothing moved."; }
        }
        transferHolder(c, "FACTION", null, buyerFaction, "");
        m.core().annals("CHARTER", "Charter " + c.id + " is sold to " + bf.name()
                + " — holder and remaining term transfer; the Annals keep the finders' names.");
        m.save();
        return "Charter " + c.id + " sold to " + bf.name() + ". Its recorded discoveries stay credited to their finders.";
    }

    private void transferHolder(CharterRec c, String kind, UUID player, UUID faction, String company) {
        // Factions' veto registry keys on holder identity: retire the old
        // holder's vetoes, then re-register this charter's discoveries
        // under the new holder (rights travel with the instrument).
        m.factions().setCharterActive(c.id, false);
        c.holderKind = kind; c.holderPlayer = player; c.holderFaction = faction; c.holderCompany = company;
        m.factions().setCharterActive(c.id, true);
        for (DiscoveryRec d : m.data().discoveriesOf(c.id)) registerVeto(c, d);
    }

    public String voidCharter(String charterId) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        c.state = "VOIDED";
        m.factions().setCharterActive(c.id, false);
        m.save();
        return "Charter " + c.id + " voided. Its vetoes fall silent; the Annals keep its finds.";
    }

    // ---------------------------------------------------------- discoveries (§C12.3)

    private void registerVeto(CharterRec c, DiscoveryRec d) {
        long windowEnds = com.argutus.crown.logic.DayMath.endOfDayMillis(d.day + cfgI("charters.refusal-window-days", 3));
        m.factions().registerDiscovery(d.claimKey,
                "PLAYER".equals(c.holderKind) ? null : c.holderFaction,
                "PLAYER".equals(c.holderKind) ? c.holderPlayer : null,
                c.id, windowEnds);
    }

    /** Re-register every live discovery veto (Factions keeps its registry in memory — install-order independence). */
    public void reregisterVetoes() {
        if (!m.factions().vetoAvailable()) return;
        for (CharterRec c : m.data().charters) {
            if (!CharterMath.charterActive(c.state, today(), c.expiryDay)) continue;
            m.factions().setCharterActive(c.id, true);
            for (DiscoveryRec d : m.data().discoveriesOf(c.id)) {
                long windowEnds = com.argutus.crown.logic.DayMath.endOfDayMillis(d.day + cfgI("charters.refusal-window-days", 3));
                if (System.currentTimeMillis() <= windowEnds) registerVeto(c, d);
            }
        }
    }

    /**
     * Record a discovery under a charter. Returns the record, or null
     * when the anchor is already in the registry (dedupe, §C12.3).
     * Handles the Annals line, the discovery claim (MAJOR), the
     * per-lineage legitimacy triumph (faction charters only), the
     * first-refusal veto registration, and the discovery bounty.
     */
    public DiscoveryRec recordDiscovery(Player discoverer, CharterRec charter, CharterMath.StructureTypeDef type,
                                        String world, int ax, int ay, int az) {
        String anchorKey = CharterMath.anchorKey(world, type.id(), ax, ay, az);
        if (m.data().discoveryByAnchor(anchorKey) != null) return null;
        DiscoveryRec d = new DiscoveryRec();
        d.id = "DS-" + (++m.data().discoverySeq);
        d.anchorKey = anchorKey;
        d.typeId = type.id();
        d.major = type.major();
        d.world = world; d.ax = ax; d.ay = ay; d.az = az;
        d.claimKey = CharterMath.claimKeyOf(world, ax, az);
        d.charterId = charter.id;
        d.discoverer = discoverer.getUniqueId();
        d.holderKind = charter.holderKind;
        d.holderPlayer = charter.holderPlayer;
        d.holderFaction = charter.holderFaction;
        d.holderCompany = charter.holderCompany;
        d.day = today();
        m.data().discoveries.add(d);

        m.core().annals("DISCOVERY", discoverer.getName() + " discovers " + type.id().replace('_', ' ')
                + " in " + world + " — under the charter of " + holderDisplay(charter)
                + " (" + charter.id + "). " + (type.major() ? "A major find: rights attach." : "A minor find, noted."));

        if (type.major()) {
            // First refusal: the TRUE BLOCKING VETO rides the Factions seam (R15).
            registerVeto(charter, d);
            // Discovery claim (§C2 object) for a faction holder.
            UUID claimHolder = charter.holderFaction;
            if (claimHolder == null && m.factions().available()) {
                var df = m.factions().factionOf(discoverer.getUniqueId());
                if (df != null) claimHolder = df.id();
            }
            if (claimHolder != null) {
                final UUID claimHolderFinal = claimHolder;
                UUID owner = m.factions().claimOwnerOf(d.claimKey);
                if (owner == null || !owner.equals(claimHolder)) {
                    boolean exists = m.data().claims.stream().anyMatch(x -> x.holder.equals(claimHolderFinal) && x.claimKey.equals(d.claimKey));
                    if (!exists) {
                        m.data().claims.add(new ClaimRec("C-" + (++m.data().claimSeq), claimHolder,
                                owner == null ? claimHolder : owner, d.claimKey, "DISCOVERY", today()));
                        d.crownClaimCreated = true;
                    }
                }
            }
            // Legitimacy: ONE triumph event per charter LINEAGE, faction charters only (§C12.3 anti-grind).
            if ("FACTION".equals(charter.holderKind) && charter.holderFaction != null) {
                boolean lineageFired = m.data().charters.stream()
                        .anyMatch(x -> x.lineage.equals(charter.lineage) && x.legitimacyFired);
                if (!lineageFired) {
                    charter.legitimacyFired = true;
                    m.recordLegitimacyEvent(charter.holderFaction, "DISCOVERY",
                            "first major discovery under charter " + charter.id + " (" + type.id() + ")");
                }
            }
            // Discovery bounty: the FIRST major discovery under a charter pays from the fund (R17).
            boolean firstMajor = m.data().discoveriesOf(charter.id).stream()
                    .filter(x -> x.major && !x.id.equals(d.id)).findAny().isEmpty();
            if (firstMajor) {
                double pay = CharterMath.bountyPayable(cfg("charters.fund.discovery-bounty", 100), m.data().bountyFund);
                if (pay > 0 && payHolder(charter, pay)) {
                    m.data().bountyFund -= pay;
                    m.core().annals("DISCOVERY", "The Frontier Bounty Fund pays " + (int) pay + " to "
                            + holderDisplay(charter) + " for the first major discovery under charter " + charter.id + ".");
                }
            }
        }
        m.save();
        discoverer.sendMessage("§6[Crown] §fDiscovery: §e" + type.id().replace('_', ' ')
                + " §f— recorded under charter " + charter.id + " (" + holderDisplay(charter) + ")."
                + (type.major() ? " Rights attach: discount, exploitation, first refusal." : " The Annals note it."));
        return d;
    }

    // ---------------------------------------------------------- the poll (§C12.3, QC3)

    /**
     * One discovery poll cycle: for each online player standing inside
     * an active charter region on the holder's side, find structure
     * instances near them — public-API structure query first (true
     * bounds), locate-polling fallback when the query is unsupported
     * in that world — and record first visits.
     */
    public void pollDiscoveries() {
        if (m.data().charters.isEmpty()) return;
        long now = today();
        for (Player p : Bukkit.getOnlinePlayers()) {
            List<CharterRec> mine = new ArrayList<>();
            for (CharterRec c : m.data().charters) {
                if (!CharterMath.charterActive(c.state, now, c.expiryDay)) continue;
                if (!c.world.equals(p.getWorld().getName())) continue;
                if (!holderSide(p, c)) continue;
                if (!CharterMath.regionContains(c.centerCx, c.centerCz, c.radius,
                        p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4)) continue;
                mine.add(c);
            }
            if (mine.isEmpty()) continue;
            Set<String> found = new HashSet<>(); // anchorKeys found this poll for this player
            queryStructures(p, mine, found);
            if (queryBrokenWorlds.contains(p.getWorld().getName())) locateFallback(p, mine, found);
            checkPacify(p);
        }
    }

    private void attributeAndRecord(Player p, List<CharterRec> mine, CharterMath.StructureTypeDef type,
                                    int ax, int ay, int az, Set<String> found) {
        String anchorKey = CharterMath.anchorKey(p.getWorld().getName(), type.id(), ax, ay, az);
        if (!found.add(anchorKey)) return;
        if (m.data().discoveryByAnchor(anchorKey) != null) return;
        int acx = Math.floorDiv(ax, 16), acz = Math.floorDiv(az, 16);
        List<CharterMath.Candidate> candidates = new ArrayList<>();
        for (CharterRec c : mine)
            if (CharterMath.regionContains(c.centerCx, c.centerCz, c.radius, acx, acz))
                candidates.add(new CharterMath.Candidate(c.id, "GRAND".equals(c.clazz), c.seq));
        // GRAND suppression across ALL active charters (not just the player's): a rival
        // grand charter covering this ground silences everyone else's polling (§C12.6).
        for (CharterRec c : m.data().charters) {
            if (!"GRAND".equals(c.clazz) || mine.contains(c)) continue;
            if (!CharterMath.charterActive(c.state, today(), c.expiryDay)) continue;
            if (!c.world.equals(p.getWorld().getName())) continue;
            if (CharterMath.regionContains(c.centerCx, c.centerCz, c.radius, acx, acz)) return;
        }
        String winner = CharterMath.attribute(candidates);
        if (winner == null) return;
        CharterRec charter = m.data().charterById(winner);
        if (charter != null) recordDiscovery(p, charter, type, p.getWorld().getName(), ax, ay, az);
    }

    private void queryStructures(Player p, List<CharterRec> mine, Set<String> found) {
        World w = p.getWorld();
        if (queryBrokenWorlds.contains(w.getName())) return;
        try {
            int pcx = p.getLocation().getBlockX() >> 4, pcz = p.getLocation().getBlockZ() >> 4;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                Collection<GeneratedStructure> structures;
                try { structures = w.getStructures(pcx + dx, pcz + dz); }
                catch (RuntimeException e) { continue; }
                if (structures == null) continue;
                for (GeneratedStructure gs : structures) {
                    if (gs == null || gs.getStructure() == null || gs.getStructure().getKey() == null) continue;
                    CharterMath.StructureTypeDef type = CharterMath.typeForRegistryKey(gs.getStructure().getKey().getKey());
                    if (type == null || !CharterMath.typeAllowedIn(type, w.getName())) continue;
                    BoundingBox bb = gs.getBoundingBox();
                    if (bb == null) continue;
                    double nearX = Math.max(bb.getMinX(), Math.min(p.getLocation().getX(), bb.getMaxX()));
                    double nearZ = Math.max(bb.getMinZ(), Math.min(p.getLocation().getZ(), bb.getMaxZ()));
                    if (CharterMath.distance(p.getLocation().getX(), p.getLocation().getZ(), nearX, nearZ) > type.vicinity()) continue;
                    attributeAndRecord(p, mine, type,
                            (int) Math.floor(bb.getCenterX()), (int) Math.floor(bb.getCenterY()), (int) Math.floor(bb.getCenterZ()), found);
                }
            }
        } catch (RuntimeException e) {
            queryBrokenWorlds.add(w.getName());
            m.plugin().getLogger().info("Structure query unsupported in world " + w.getName()
                    + " (" + e.getMessage() + ") - charter detection falls back to locate-polling there (QC3).");
        }
    }

    /** The spec's baseline (§C12.3): registry locate from the player's position, vicinity circles. */
    private void locateFallback(Player p, List<CharterRec> mine, Set<String> found) {
        World w = p.getWorld();
        for (CharterMath.StructureTypeDef type : CharterMath.STRUCTURE_TYPES) {
            if (!CharterMath.typeAllowedIn(type, w.getName())) continue;
            org.bukkit.generator.structure.Structure structure = null;
            for (var s : Registry.STRUCTURE) {
                if (s.getKey() != null && type.matchesRegistryKey(s.getKey().getKey())) { structure = s; break; }
            }
            if (structure == null) continue;
            try {
                StructureSearchResult result = w.locateNearestStructure(p.getLocation(), structure, type.vicinity(), false);
                if (result == null || result.getLocation() == null) continue;
                Location loc = result.getLocation();
                if (CharterMath.distance(p.getLocation().getX(), p.getLocation().getZ(), loc.getX(), loc.getZ()) > type.vicinity()) continue;
                attributeAndRecord(p, mine, type, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(), found);
            } catch (RuntimeException ignored) { /* a type the platform cannot locate simply never falls back */ }
        }
    }

    // ---------------------------------------------------------- pacification (threat bounty, §C12.2)

    /** CharterListener reports a spawner broken inside a discovered structure's bounds. */
    public void noteSpawnerBroken(DiscoveryRec d) { spawnerBrokenAnchors.add(d.anchorKey); }

    private static final Set<String> HOSTILE_TYPES = Set.of(
            "ocean_monument", "ancient_city", "stronghold", "nether_fortress", "bastion_remnant", "trial_chambers", "woodland_mansion");

    private void checkPacify(Player p) {
        for (DiscoveryRec d : m.data().discoveries) {
            if (!d.major || d.pacified || !HOSTILE_TYPES.contains(d.typeId)) continue;
            if (!spawnerBrokenAnchors.contains(d.anchorKey)) continue;
            CharterRec c = m.data().charterById(d.charterId);
            if (c == null || !holderSide(p, c)) continue;
            if (!d.world.equals(p.getWorld().getName())) continue;
            CharterMath.StructureTypeDef type = CharterMath.typeById(d.typeId);
            if (type == null) continue;
            if (CharterMath.distance(p.getLocation().getX(), p.getLocation().getZ(), d.ax, d.az) > type.vicinity()) continue;
            World w = p.getWorld();
            int acx = Math.floorDiv(d.ax, 16), acz = Math.floorDiv(d.az, 16);
            if (!w.isChunkLoaded(acx, acz)) continue;
            boolean spawnerLeft = false;
            for (var te : w.getChunkAt(acx, acz).getTileEntities())
                if (te instanceof org.bukkit.block.CreatureSpawner) { spawnerLeft = true; break; }
            if (spawnerLeft) continue;
            d.pacified = true;
            spawnerBrokenAnchors.remove(d.anchorKey);
            double pay = CharterMath.bountyPayable(cfg("charters.fund.threat-bounty", 150), m.data().bountyFund);
            if (pay > 0 && payHolder(c, pay)) {
                m.data().bountyFund -= pay;
                m.core().annals("DISCOVERY", "The frontier threat at " + d.typeId.replace('_', ' ') + " (" + d.id
                        + ") is pacified; the Fund pays " + (int) pay + " to " + holderDisplay(c) + ".");
            } else {
                m.core().annals("DISCOVERY", "The frontier threat at " + d.typeId.replace('_', ' ') + " (" + d.id + ") is pacified.");
            }
            m.save();
        }
    }

    // ---------------------------------------------------------- exploitation gating (§C12.4 right 2, R19)

    /**
     * The discovery whose bounds hold this position and whose gating is
     * live, or null. Landowner supersession (§C12.7): inside a third
     * party's own claims the charter gates nothing.
     */
    public DiscoveryRec gatingAt(String world, double x, double z) {
        for (DiscoveryRec d : m.data().discoveries) {
            if (!d.world.equals(world)) continue;
            CharterRec c = m.data().charterById(d.charterId);
            if (c == null) continue;
            if (!CharterMath.gatingLive(today(), c.expiryDay, cfgI("charters.grace-days", 3), c.state)) continue;
            CharterMath.StructureTypeDef type = CharterMath.typeById(d.typeId);
            if (type == null) continue;
            if (!d.major && today() > d.day + cfgI("charters.minor-loot-window-days", 7)) continue; // minor: loot window only
            if (CharterMath.distance(x, z, d.ax, d.az) > type.vicinity()) continue;
            UUID owner = m.factions().available() ? m.factions().claimOwnerOf(d.claimKey) : null;
            if (owner != null && !owner.equals(c.holderFaction)) continue; // the landowner's rights supersede
            return d;
        }
        return null;
    }

    /** May this player use the gated structure? Holder's people + holder-named guests (R19 — manual only). */
    public boolean canUse(Player p, DiscoveryRec d) {
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null) return true;
        if (holderSide(p, c)) return true;
        return d.guests.contains(p.getUniqueId().toString());
    }

    public String addGuest(Player actor, String discoveryId, Player guest) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return "No such discovery.";
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null || !holderSide(actor, c)) return "Only the rights holder names guests at a structure (R19 — by hand, per structure).";
        if (!d.guests.contains(guest.getUniqueId().toString())) d.guests.add(guest.getUniqueId().toString());
        m.save();
        return guest.getName() + " is named a guest at " + d.typeId.replace('_', ' ') + " (" + d.id + "). Allies are NOT auto-extended — every guest is named, per structure.";
    }

    public String removeGuest(Player actor, String discoveryId, Player guest) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return "No such discovery.";
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null || !holderSide(actor, c)) return "Only the rights holder unnames guests.";
        d.guests.remove(guest.getUniqueId().toString());
        m.save();
        return guest.getName() + " is no longer a guest at " + d.id + ".";
    }

    // ---------------------------------------------------------- first refusal: economic path (§C12.4 right 3 fallback)

    /** The holder buys a third party's claim over its discovered structure at its paid cost (Factions rails). */
    public String buyClaim(Player actor, String discoveryId) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return "No such discovery.";
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null || !holderSide(actor, c)) return "Only the charter holder may buy the claim over its find.";
        UUID owner = m.factions().claimOwnerOf(d.claimKey);
        if (owner == null) return "Nobody claims that ground — it sits unclaimed (your veto may still be running). Claim it yourself at the charter discount.";
        if (owner.equals(c.holderFaction)) return "Your own faction already holds that ground.";
        var ownerInfo = m.factions().byId(owner);
        double cost = CharterMath.claimPrice(ownerInfo == null ? 20 : ownerInfo.claimCount(),
                cfg("charters.claim-tier1", 25), cfg("charters.claim-tier2", 40), cfg("charters.claim-tier3", 50));
        UUID payerFaction = c.holderFaction;
        if (payerFaction == null) {
            var af = m.factions().factionOf(actor.getUniqueId());
            if (af == null) return "A personal holder buys claim ground through their faction — you have none.";
            payerFaction = af.id();
        }
        if (!m.factions().treasuryWithdraw(payerFaction, cost)) return "The buyout costs " + (int) cost + " (its paid cost) and the treasury cannot cover it.";
        if (!m.factions().transferClaim(d.claimKey, owner, payerFaction)) {
            m.factions().treasuryDeposit(payerFaction, cost);
            return "The claim transfer failed at the Factions level — nothing moved.";
        }
        m.factions().treasuryDeposit(owner, cost);
        d.announced = true;
        m.core().annals("CHARTER", holderDisplay(c) + " buys the claim over its discovered "
                + d.typeId.replace('_', ' ') + " from " + m.nameOf(owner) + " at its paid cost (" + (int) cost + ").");
        m.save();
        return "The claim over " + d.typeId.replace('_', ' ') + " is yours for " + (int) cost + " — paid to " + m.nameOf(owner) + " in full.";
    }

    /** The holder releases first refusal: veto released; if a third party already holds the ground, compensation flows claimer -> holder. */
    public String releaseRefusal(Player actor, String discoveryId) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return "No such discovery.";
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null || !holderSide(actor, c)) return "Only the charter holder may release first refusal.";
        boolean vetoReleased = m.factions().releaseClaimVeto(d.claimKey,
                "PLAYER".equals(c.holderKind) ? null : c.holderFaction,
                "PLAYER".equals(c.holderKind) ? c.holderPlayer : null);
        UUID owner = m.factions().claimOwnerOf(d.claimKey);
        if (owner != null && !owner.equals(c.holderFaction)) {
            var ownerInfo = m.factions().byId(owner);
            double cost = CharterMath.claimPrice(ownerInfo == null ? 20 : ownerInfo.claimCount(),
                    cfg("charters.claim-tier1", 25), cfg("charters.claim-tier2", 40), cfg("charters.claim-tier3", 50));
            double comp = CharterMath.compensation(cost, cfg("charters.compensation-fraction", 0.5));
            double moved = m.factions().transfer(owner, c.holderFaction == null
                    ? m.factions().factionOf(actor.getUniqueId()) == null ? null : m.factions().factionOf(actor.getUniqueId()).id()
                    : c.holderFaction, comp);
            if (moved > 0) {
                m.core().annals("CHARTER", m.nameOf(owner) + " pays charter compensation of " + (int) moved
                        + " to " + holderDisplay(c) + " for building on its discovered " + d.typeId.replace('_', ' ') + ".");
                m.save();
                return "Released. " + m.nameOf(owner) + " keeps the land and pays you " + (int) moved + " in charter compensation.";
            }
            return "Released. (Compensation could not move — the claimer's treasury is short; the release stands.)";
        }
        m.save();
        return vetoReleased ? "First refusal released — the ground over " + d.typeId.replace('_', ' ') + " may be claimed by anyone."
                : "Released. (No live veto stood on that ground.)";
    }

    // ---------------------------------------------------------- claim discount (§C12.4 right 1)

    /**
     * Called from CrownManager.observeOwnership when a faction TAKES a
     * claim: if the taker holds an active charter covering the claim,
     * the discount fraction of the tiered price is rebated from the
     * Frontier Bounty Fund (fees in, rebates out — the aggregate never
     * grows, R17). Once per claim per faction.
     */
    public void discountRebateFor(UUID faction, String claimKey) {
        String marker = faction + "|" + claimKey;
        if (m.data().rebatedClaims.contains(marker)) return;
        String[] parts = claimKey.split(":");
        if (parts.length != 3) return;
        int cx, cz;
        try { cx = Integer.parseInt(parts[1]); cz = Integer.parseInt(parts[2]); } catch (NumberFormatException e) { return; }
        for (CharterRec c : m.data().charters) {
            if (!faction.equals(c.holderFaction)) continue;
            if (!CharterMath.charterActive(c.state, today(), c.expiryDay)) continue;
            if (!c.world.equals(parts[0])) continue;
            if (!CharterMath.regionContains(c.centerCx, c.centerCz, c.radius, cx, cz)) continue;
            var info = m.factions().byId(faction);
            int heldBefore = info == null ? 1 : Math.max(0, info.claimCount() - 1);
            double price = CharterMath.claimPrice(heldBefore,
                    cfg("charters.claim-tier1", 25), cfg("charters.claim-tier2", 40), cfg("charters.claim-tier3", 50));
            double rebate = price * (1 - cfg("charters.claim-discount-factor", 0.5));
            double pay = CharterMath.bountyPayable(rebate, m.data().bountyFund);
            m.data().rebatedClaims.add(marker);
            if (pay > 0 && m.factions().treasuryDeposit(faction, pay)) {
                m.data().bountyFund -= pay;
                m.notifyLeader(faction, "Charter discount: " + (int) pay + " rebated on your claim at " + claimKey
                        + " — the frontier subsidizes settling what you explored (charter " + c.id + ").");
            }
            m.save();
            return;
        }
    }

    // ---------------------------------------------------------- prospects (§C12.5, R14)

    /** Chunk-generation survey: bounded, capped, off the main thread (snapshot), region-level and approximate. */
    public void onNewChunk(org.bukkit.Chunk chunk) {
        if (!m.plugin().getConfig().getBoolean("charters.prospects.enabled", true)) return;
        CharterRec charter = null;
        for (CharterRec c : m.data().charters) {
            if (!CharterMath.charterActive(c.state, today(), c.expiryDay)) continue;
            if (!c.world.equals(chunk.getWorld().getName())) continue;
            if (CharterMath.regionContains(c.centerCx, c.centerCz, c.radius, chunk.getX(), chunk.getZ())) { charter = c; break; }
        }
        if (charter == null) return;
        final CharterRec target = charter;
        final org.bukkit.ChunkSnapshot snap;
        try { snap = chunk.getChunkSnapshot(false, false, false); }
        catch (RuntimeException e) { return; }
        final int minY = chunk.getWorld().getMinHeight(), maxY = chunk.getWorld().getMaxHeight();
        Bukkit.getScheduler().runTaskAsynchronously(m.plugin(), () -> {
            Map<String, Integer> counts = new HashMap<>();
            // Bounded scan: watch-list match only (ordinal enum switch —
            // the fast shape CharterMath.tally measures), per-type caps,
            // early exit. Off the main thread, frontier chunks only.
            Map<String, Integer> tally = new HashMap<>();
            outer:
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = minY; y < maxY; y++) {
                String name = switch (snap.getBlockType(x, y, z)) {
                    case SPAWNER -> "SPAWNER";
                    case SCULK, SCULK_CATALYST, SCULK_SHRIEKER, SCULK_SENSOR -> "SCULK";
                    case AMETHYST_BLOCK, BUDDING_AMETHYST -> "AMETHYST";
                    case CALCITE -> "CALCITE";
                    case ANCIENT_DEBRIS -> "ANCIENT_DEBRIS";
                    default -> null;
                };
                if (name == null) continue;
                int c = tally.getOrDefault(name, 0);
                if (c < CharterMath.SCAN_CAP_PER_TYPE) tally.put(name, c + 1);
                boolean allCapped = true;
                for (String w : new String[]{"SPAWNER", "SCULK", "AMETHYST", "CALCITE", "ANCIENT_DEBRIS"})
                    if (tally.getOrDefault(w, 0) < CharterMath.SCAN_CAP_PER_TYPE) { allCapped = false; break; }
                if (allCapped) break outer;
            }
            counts.putAll(tally);
            String prospect = CharterMath.prospectFor(counts);
            if (prospect.isEmpty()) return;
            String where = snap.getWorldName() + ":" + snap.getX() + ":" + snap.getZ();
            Bukkit.getScheduler().runTask(m.plugin(), () -> {
                String line = target.id + "|" + today() + "|" + prospect + "|" + where;
                if (m.data().prospects.stream().anyMatch(l -> l.endsWith("|" + where))) return;
                m.data().prospects.add(line);
                m.core().annals("SURVEY", "Survey note under " + holderDisplay(target) + " (charter " + target.id
                        + "): " + prospect + " — near " + where + " (approximate; the survey sees counts, not veins).");
                m.save();
            });
        });
    }

    // ---------------------------------------------------------- daily (§C12.8)

    public void daily(long now) {
        long grace = cfgI("charters.grace-days", 3);
        for (CharterRec c : m.data().charters) {
            if ("ACTIVE".equals(c.state) && now > c.expiryDay) {
                c.state = "EXPIRED"; // silent, per §C12.1: the rights simply end
                m.factions().setCharterActive(c.id, false);
            }
            if (("EXPIRED".equals(c.state)) && now > c.expiryDay + grace) {
                // Discovery claims lapse on the grace clock (§C12.8).
                for (DiscoveryRec d : m.data().discoveriesOf(c.id)) {
                    if (!d.crownClaimCreated) continue;
                    UUID holder = d.holderFaction;
                    if (holder != null) m.data().claims.removeIf(x -> x.holder.equals(holder)
                            && x.claimKey.equals(d.claimKey) && "DISCOVERY".equals(x.kind));
                    d.crownClaimCreated = false;
                }
            }
        }
    }

    // ---------------------------------------------------------- BlueMap frontier (§C12.11)

    public List<com.argutus.crown.hook.BlueMapHook.ShapeSpec> frontierShapes() {
        List<com.argutus.crown.hook.BlueMapHook.ShapeSpec> shapes = new ArrayList<>();
        for (CharterRec c : m.data().charters) {
            if (!CharterMath.charterActive(c.state, today(), c.expiryDay)) continue;
            int rgb = c.holderFaction != null ? Math.abs(c.holderFaction.hashCode()) % 0xFFFFFF
                    : Math.abs(Objects_hash(c.id)) % 0xFFFFFF;
            shapes.add(new com.argutus.crown.hook.BlueMapHook.ShapeSpec("charter:" + c.id,
                    "Chartered frontier: " + holderDisplay(c) + " (" + c.clazz.toLowerCase() + " charter " + c.id + ")",
                    (c.centerCx - c.radius) * 16.0, (c.centerCz - c.radius) * 16.0,
                    (c.centerCx + c.radius + 1) * 16.0, (c.centerCz + c.radius + 1) * 16.0,
                    rgb, -1, 0.18));
        }
        return shapes;
    }

    private static int Objects_hash(String s) { return s == null ? 0 : s.hashCode(); }
}
