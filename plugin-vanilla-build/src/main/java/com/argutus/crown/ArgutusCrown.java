package com.argutus.crown;

import com.argutus.crown.command.CrownCommand;
import com.argutus.crown.gui.CrownHub;
import com.argutus.crown.hook.CoreHook;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.hook.FaithHook;
import com.argutus.crown.hook.NpcsHook;
import com.argutus.crown.hook.SiblingHooks;
import com.argutus.crown.logic.OccupationMath;
import com.argutus.crown.model.SubjectRec;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * ArgutusCrown 1.2.1 — the grand-strategy addon for ArgutusFactions
 * (SPEC.md §C0–§C11, "the Paradox pack"). Separate jar, softdepends on
 * ArgutusFactions / ArgutusCore / ArgutusNpcs / ArgutusFaith / Vault /
 * BlueMap and degrades gracefully: no Factions -> data-only shell; no
 * NPCs -> citizen counts read 0; no Faith -> no sanction/holy claims;
 * no Core -> chronicle goes to the log; no BlueMap -> no map layers.
 *
 * §C0 LAW: it must happen TO the player or PAY the player — this plugin
 * contains no chore surfaces at all. The Director (daily cycle) carries
 * tribute, exhaustion, settling, desire, decay and renewal.
 *
 * PUBLIC API (consumed reflectively by sibling plugins — signatures
 * deliberately stay String/UUID/double/int):
 *   legitimacyOf, legitimacyBand, exhaustionOf, prestigeOf,
 *   recordPrestige, overlordOf, subjectCount, claimCount, isCore,
 *   occupationSettling, occupationTaxFactor, and (§C11, 1.1.0)
 *   isUnionPartner, hasMutualDefense, canDeclareWarIndependently.
 * There is deliberately NO legitimacy grant API: legitimacy is derived
 * from Crown's event ledger and nothing else (§C4 invariant).
 */
public final class ArgutusCrown extends JavaPlugin {
    private CrownManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        FaithHook faith = new FaithHook(getLogger());
        CoreHook core = new CoreHook(getLogger());
        var blueMap = new com.argutus.crown.hook.BlueMapHook(getLogger());
        SiblingHooks siblings = new SiblingHooks(getLogger());
        boolean fOk = factions.available();
        manager = new CrownManager(this, factions, npcs, faith, core, blueMap, siblings);
        manager.enable();
        manager.startScheduler();
        CrownHub hub = new CrownHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        getServer().getPluginManager().registerEvents(new CharterListener(manager), this);
        CrownCommand cmd = new CrownCommand(hub, manager);
        if (getCommand("crown") != null) {
            getCommand("crown").setExecutor(cmd);
            getCommand("crown").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusCrown enabled - factionsHook=" + fOk
                + ", subjects=" + manager.data().subjects.size()
                + ", claims=" + manager.data().claims.size()
                + ", occupations=" + manager.data().occupations.size());
        if (!fOk) getLogger().warning("ArgutusCrown running WITHOUT ArgutusFactions: grand-strategy systems disabled.");
    }

    @Override
    public void onDisable() { if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public CrownManager manager() { return manager; }

    // ---------------------------------------------------------- public API
    // 1.2.1 (HIGH-4): EVERY entry point null-guards `manager` (the
    // ArgutusArtifacts / ArgutusJustice pattern) - a reflective caller
    // arriving before enable completes or after a failed enable gets
    // the documented degrade (0 / false / empty / neutral default),
    // never an NPE.

    public double legitimacyOf(UUID factionId) { return manager == null ? 0 : manager.legitimacy(factionId); }
    public String legitimacyBand(UUID factionId) { return manager == null ? "" : manager.legitimacyBand(factionId); }
    public double exhaustionOf(UUID factionId) { return manager == null ? 0 : manager.exhaustionOf(factionId); }
    public double prestigeOf(UUID factionId) { return manager == null ? 0 : manager.prestigeOf(factionId); }

    /** Prestige is a reward currency other systems may pay in (Faith's Theocracy cure bonus reads here). */
    public void recordPrestige(UUID factionId, double amount, String why) { if (manager != null) manager.addPrestige(factionId, amount, why); }

    /** The faction's overlord, or null when it answers to nobody. */
    public UUID overlordOf(UUID factionId) {
        if (manager == null) return null;
        SubjectRec s = manager.data().subjectOf(factionId);
        return s == null ? null : s.overlord;
    }

    public int subjectCount(UUID overlordId) { return manager == null ? 0 : manager.data().subjectsOf(overlordId).size(); }

    /** Diplomatic claims the holder presses against the target faction. */
    public int claimCount(UUID holder, UUID target) {
        if (manager == null) return 0;
        int n = 0;
        for (var c : manager.data().claims) if (c.holder.equals(holder) && c.targetFaction.equals(target)) n++;
        return n;
    }

    public boolean isCore(UUID factionId, String claimKey) { return manager != null && manager.isCore(factionId, claimKey); }

    /** §C11: true when the two factions are partners in one ACTIVE personal union (either order). */
    public boolean isUnionPartner(UUID a, UUID b) { return manager != null && manager.isUnionPartner(a, b); }

    /** §C11 union law: mutual defence between union partners is automatic — a standing relation. */
    public boolean hasMutualDefense(UUID a, UUID b) { return manager != null && manager.hasMutualDefense(a, b); }

    /** §C11 union law: a junior partner's separate war requires the sovereign's assent (recorded in Crown). */
    public boolean canDeclareWarIndependently(UUID factionId) { return manager != null && manager.canDeclareWarIndependently(factionId); }

    // -------------------------------------- Phase 10 seam APIs (1.2.0)
    // The legitimacy append: the canonical name is recordLegitimacyEvent
    // (UUID, String, String) — the exact signature Artifacts' and
    // Factions' CrownHooks probe on this class. It appends a PRICED
    // ledger EVENT through Crown's own ledger path (§C4: legitimacy is
    // derived from the ledger and nothing else — this is an event
    // door, not a score door; unknown classes are refused).

    public boolean recordLegitimacyEvent(UUID factionId, String eventClass, String context) {
        return manager != null && manager.recordLegitimacyEvent(factionId, eventClass, context);
    }

    /** Delegating alias (Artifacts probes this name too). */
    public boolean appendLegitimacyEvent(UUID factionId, String eventClass, String context) {
        return manager != null && manager.recordLegitimacyEvent(factionId, eventClass, context);
    }

    /** Delegating alias (Artifacts probes this name too). */
    public boolean recordCrownEvent(UUID factionId, String eventClass, String context) {
        return manager != null && manager.recordLegitimacyEvent(factionId, eventClass, context);
    }

    /** Companies §18.8: consume one structured CROWN_EVENT line into the legitimacy ledger. */
    public boolean consumeCrownEventLine(String line) { return manager != null && manager.consumeCrownEventLine(line); }

    /** Companies §18.8, direct form: a sovereign default as a priced ledger event. */
    public boolean recordSovereignDefault(UUID factionId, String detail) {
        return manager != null && manager.recordSovereignDefault(factionId, detail);
    }

    /** §C12: the Frontier Bounty Fund balance (fee-fed only — R17). */
    public double frontierBountyFund() { return manager == null ? 0 : manager.data().bountyFund; }

    /** §C12: active charters currently riding (all holders). */
    public int activeCharterCount() {
        if (manager == null) return 0;
        int n = 0;
        for (var c : manager.data().charters)
            if ("ACTIVE".equals(c.state) && CrownManager.today() <= c.expiryDay) n++;
        return n;
    }

    /** Settling % of an occupied claim, or -1 when the claim is not under occupation. */
    public double occupationSettling(String claimKey) {
        if (manager == null) return -1;
        var o = manager.data().occupationAt(claimKey);
        return o == null ? -1 : o.settling;
    }

    /** Tax-yield factor of a claim under occupation (1.0 when settled or unoccupied). */
    public double occupationTaxFactor(String claimKey) {
        if (manager == null) return 1.0;
        var o = manager.data().occupationAt(claimKey);
        if (o == null) return 1.0;
        return OccupationMath.taxFactor(o.settling, getConfig().getDouble("occupation.tax-floor", 0.4));
    }
}
