package com.argutus.crown;

import com.argutus.crown.command.CrownCommand;
import com.argutus.crown.gui.CrownHub;
import com.argutus.crown.hook.CoreHook;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.hook.FaithHook;
import com.argutus.crown.hook.NpcsHook;
import com.argutus.crown.logic.OccupationMath;
import com.argutus.crown.model.SubjectRec;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * ArgutusCrown 1.1.0 — the grand-strategy addon for ArgutusFactions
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
        boolean fOk = factions.available();
        manager = new CrownManager(this, factions, npcs, faith, core, blueMap);
        manager.enable();
        manager.startScheduler();
        CrownHub hub = new CrownHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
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

    public double legitimacyOf(UUID factionId) { return manager.legitimacy(factionId); }
    public String legitimacyBand(UUID factionId) { return manager.legitimacyBand(factionId); }
    public double exhaustionOf(UUID factionId) { return manager.exhaustionOf(factionId); }
    public double prestigeOf(UUID factionId) { return manager.prestigeOf(factionId); }

    /** Prestige is a reward currency other systems may pay in (Faith's Theocracy cure bonus reads here). */
    public void recordPrestige(UUID factionId, double amount, String why) { manager.addPrestige(factionId, amount, why); }

    /** The faction's overlord, or null when it answers to nobody. */
    public UUID overlordOf(UUID factionId) {
        SubjectRec s = manager.data().subjectOf(factionId);
        return s == null ? null : s.overlord;
    }

    public int subjectCount(UUID overlordId) { return manager.data().subjectsOf(overlordId).size(); }

    /** Diplomatic claims the holder presses against the target faction. */
    public int claimCount(UUID holder, UUID target) {
        int n = 0;
        for (var c : manager.data().claims) if (c.holder.equals(holder) && c.targetFaction.equals(target)) n++;
        return n;
    }

    public boolean isCore(UUID factionId, String claimKey) { return manager.isCore(factionId, claimKey); }

    /** §C11: true when the two factions are partners in one ACTIVE personal union (either order). */
    public boolean isUnionPartner(UUID a, UUID b) { return manager.isUnionPartner(a, b); }

    /** §C11 union law: mutual defence between union partners is automatic — a standing relation. */
    public boolean hasMutualDefense(UUID a, UUID b) { return manager.hasMutualDefense(a, b); }

    /** §C11 union law: a junior partner's separate war requires the sovereign's assent (recorded in Crown). */
    public boolean canDeclareWarIndependently(UUID factionId) { return manager.canDeclareWarIndependently(factionId); }

    /** Settling % of an occupied claim, or -1 when the claim is not under occupation. */
    public double occupationSettling(String claimKey) {
        var o = manager.data().occupationAt(claimKey);
        return o == null ? -1 : o.settling;
    }

    /** Tax-yield factor of a claim under occupation (1.0 when settled or unoccupied). */
    public double occupationTaxFactor(String claimKey) {
        var o = manager.data().occupationAt(claimKey);
        if (o == null) return 1.0;
        return OccupationMath.taxFactor(o.settling, getConfig().getDouble("occupation.tax-floor", 0.4));
    }
}
