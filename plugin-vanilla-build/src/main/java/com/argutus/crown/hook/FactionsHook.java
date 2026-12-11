package com.argutus.crown.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) — the house pattern,
 * extended for Crown's needs: full claim sets + claim times, member ranks,
 * war state with per-side scores, relations, and the United Kingdom merge
 * primitives (live-collection transfer + manager save). If Factions is
 * absent, available() is false and Crown degrades to a data-only shell.
 *
 * Resolved API (verified against Factions 1.4.0):
 *   ArgutusFactions#manager() -> FactionManager: factionOf(UUID), byId(UUID),
 *   factions(), wars(), relationBetween(Faction, Faction), save()
 *   Faction: id(), name(), governmentId(), leader(), members(), claims(),
 *   claimTimes(), treasury(), createdAt(), compositionStatus(),
 *   compositionRace(), compositionShare(), hasHome(), homeWorld/X/Z
 *   WarData (public fields): since, types, scoreA, scoreB, endedAt;
 *   method scoreFor(String pairKey, UUID factionId)
 *   TreasuryLedger: balance(), deposit(double), withdraw(double)
 */
public final class FactionsHook implements RetryableHook {

    public record FactionInfo(UUID id, String name, String governmentId, UUID leader,
                              double treasuryBalance, Set<String> claims, Map<String, Long> claimTimes,
                              Map<UUID, Integer> memberRanks, long createdAt,
                              String compositionStatus, String compositionRace, double compositionShare,
                              String homeClaimKey) {
        public int memberCount() { return memberRanks.size(); }
        public int claimCount() { return claims.size(); }
    }

    public record WarInfo(UUID a, UUID b, long since, String types, double scoreA, double scoreB, long endedAt) {
        public double scoreFor(UUID factionId) { return factionId.equals(a) ? scoreA : scoreB; }
        public boolean active() { return endedAt <= 0; }
    }

    private final Logger logger;
    private boolean resolved, ok, hardFailed;
    private boolean transientLogged;
    private Object manager;
    private Method factionOfMethod, byIdMethod, allFactionsMethod, warsMethod, relationMethod, saveMethod;
    private Method fId, fName, fGov, fLeader, fClaims, fClaimTimes, fTreasury, fMembers, fCreatedAt;
    private Method fCompositionStatus, fCompositionRace, fCompositionShare;
    private Method fHasHome, fHomeWorld, fHomeX, fHomeZ;
    private Method warScoreFor;
    private Field warSince, warTypes, warEndedAt;
    private Field memberRankField;
    private Method tBalance, tDeposit, tWithdraw;

    public FactionsHook(Logger logger) { this.logger = logger; }

    // 1.2.1 (HIGH-1, sharpest teeth): transients (plugin absent / not
    // yet enabled / manager still null) are NEVER latched - resolution
    // is re-attempted at every use; only a genuine reflective failure
    // against an enabled, manager-bearing target hard-caches.
    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (plugin == null || !plugin.isEnabled()) {
                if (!transientLogged) { transientLogged = true;
                    logger.warning("ArgutusFactions not present/enabled yet - ArgutusCrown retries the hook at use time "
                            + "(data-only shell until it connects)."); }
                return false;
            }
            manager = plugin.getClass().getMethod("manager").invoke(plugin);
            if (manager == null) {
                if (!transientLogged) { transientLogged = true;
                    logger.warning("ArgutusFactions manager not built yet - ArgutusCrown retries the hook at use time."); }
                return false;
            }
            Class<?> mgr = manager.getClass();
            factionOfMethod = mgr.getMethod("factionOf", UUID.class);
            byIdMethod = mgr.getMethod("byId", UUID.class);
            allFactionsMethod = mgr.getMethod("factions");
            warsMethod = mgr.getMethod("wars");
            saveMethod = mgr.getMethod("save");
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            relationMethod = mgr.getMethod("relationBetween", factionClass, factionClass);
            fId = factionClass.getMethod("id");
            fName = factionClass.getMethod("name");
            fGov = factionClass.getMethod("governmentId");
            fLeader = factionClass.getMethod("leader");
            fClaims = factionClass.getMethod("claims");
            fClaimTimes = factionClass.getMethod("claimTimes");
            fTreasury = factionClass.getMethod("treasury");
            fMembers = factionClass.getMethod("members");
            fCreatedAt = factionClass.getMethod("createdAt");
            try { fCompositionStatus = factionClass.getMethod("compositionStatus"); } catch (NoSuchMethodException ignored) {}
            try { fCompositionRace = factionClass.getMethod("compositionRace"); } catch (NoSuchMethodException ignored) {}
            try { fCompositionShare = factionClass.getMethod("compositionShare"); } catch (NoSuchMethodException ignored) {}
            try { fHasHome = factionClass.getMethod("hasHome"); fHomeWorld = factionClass.getMethod("homeWorld");
                  fHomeX = factionClass.getMethod("homeX"); fHomeZ = factionClass.getMethod("homeZ"); }
            catch (NoSuchMethodException ignored) { fHasHome = null; }
            Class<?> warClass = Class.forName("com.argutus.factions.FactionManager$WarData");
            warScoreFor = warClass.getMethod("scoreFor", String.class, UUID.class);
            warSince = warClass.getField("since");
            warTypes = warClass.getField("types");
            warEndedAt = warClass.getField("endedAt");
            Class<?> memberDataClass = Class.forName("com.argutus.factions.model.Faction$MemberData");
            memberRankField = memberDataClass.getField("rank");
            ok = true; resolved = true;
            logger.info("ArgutusFactions hooked - Crown grand-strategy layer live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFactions hook failed (" + e.getMessage() + ") - Crown runs as a data-only shell.");
            ok = false; resolved = true; hardFailed = true;
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusFactions"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return hardFailed; }

    // ------------------------------------------------------------------
    // Phase 10 veto seam (Factions 1.6.0, PUBLISHED contract — Crown
    // consumes it EXACTLY as published, install-order independent):
    // the methods live on the ArgutusFactions PLUGIN class:
    //   registerDiscovery(claimKey, holderFactionId, holderPlayerId,
    //                     charterId, windowEndsAt)   (windowEndsAt <= 0
    //                     -> now + Factions' veto.refusal-window-days, 3)
    //   setCharterActive(charterId, active)
    //   releaseClaimVeto(claimKey, holderFactionId, holderPlayerId)
    //   activeClaimVeto(claimKey, claimerFactionId, claimerPlayerId)
    //                     -> ClaimVeto.Discovery (a record in Factions'
    //                     classloader; read tolerantly by accessor name)
    // War half (§C11 R1): registerWarDeclarationVeto /
    // unregisterWarDeclarationVeto take a Factions WarDeclarationVeto
    // callback — supplied here as a dynamic proxy over that interface —
    // and warDeclarationVetoReason(declarer, target) reads it back.
    // ------------------------------------------------------------------

    private Object factionsPlugin;
    private Method vRegisterDiscovery, vSetCharterActive, vReleaseClaimVeto, vActiveClaimVeto;
    private Method vRegisterWarVeto, vUnregisterWarVeto, vWarVetoReason;
    private Object warVetoProxy;
    private boolean vetoTried, vetoOk, vetoHardFailed;
    private boolean vetoTransientLogged;

    // 1.2.1 (HIGH-1): the veto seam follows the same discipline as the
    // main seam - absent / not-enabled NEVER latches, so a late Factions
    // connect re-runs veto resolution (and CrownManager re-registers the
    // war veto + charter vetoes on late connect). Only a genuine
    // signature failure against an enabled Factions hard-caches.
    private boolean resolveVeto() {
        if (vetoTried) return vetoOk;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (plugin == null || !plugin.isEnabled()) {
                if (!vetoTransientLogged) { vetoTransientLogged = true;
                    logger.info("Factions veto seam: Factions not present/enabled yet - veto resolution retries at use time."); }
                return false;
            }
            vetoTried = true;
            factionsPlugin = plugin;
            Class<?> pc = plugin.getClass();
            vRegisterDiscovery = pc.getMethod("registerDiscovery", String.class, UUID.class, UUID.class, String.class, long.class);
            vSetCharterActive = pc.getMethod("setCharterActive", String.class, boolean.class);
            vReleaseClaimVeto = pc.getMethod("releaseClaimVeto", String.class, UUID.class, UUID.class);
            vActiveClaimVeto = pc.getMethod("activeClaimVeto", String.class, UUID.class, UUID.class);
            vRegisterWarVeto = pc.getMethod("registerWarDeclarationVeto",
                    Class.forName("com.argutus.factions.logic.WarDeclarationVeto"));
            vUnregisterWarVeto = pc.getMethod("unregisterWarDeclarationVeto",
                    Class.forName("com.argutus.factions.logic.WarDeclarationVeto"));
            vWarVetoReason = pc.getMethod("warDeclarationVetoReason", UUID.class, UUID.class);
            vetoOk = true;
            logger.info("Factions veto seam hooked (R15 claim veto + R1 war veto) - charter first refusal is a TRUE BLOCKING VETO.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("Factions veto seam unavailable (" + e.getMessage() + ") - charter vetoes degrade to Crown-side records only.");
            vetoOk = false; vetoHardFailed = true;
            return false;
        }
    }

    public boolean vetoAvailable() { return resolveVeto(); }

    /** RetryableHook adapter over the veto seam, for the retry driver. */
    public RetryableHook vetoHook() {
        return new RetryableHook() {
            @Override public String hookName() { return "ArgutusFactions veto seam"; }
            @Override public boolean attemptConnect() { return vetoAvailable(); }
            @Override public boolean isConnected() { return vetoTried && vetoOk; }
            @Override public boolean isHardFailed() { return vetoHardFailed; }
        };
    }

    /** Register one discovered structure's first-refusal veto with Factions (windowEndsAt <= 0 -> Factions' default window). */
    public void registerDiscovery(String claimKey, UUID holderFactionId, UUID holderPlayerId, String charterId, long windowEndsAt) {
        if (!resolveVeto()) return;
        try { vRegisterDiscovery.invoke(factionsPlugin, claimKey, holderFactionId, holderPlayerId, charterId, windowEndsAt); }
        catch (ReflectiveOperationException e) { logger.warning("registerDiscovery failed: " + e.getMessage()); }
    }

    public void setCharterActive(String charterId, boolean active) {
        if (!resolveVeto()) return;
        try { vSetCharterActive.invoke(factionsPlugin, charterId, active); }
        catch (ReflectiveOperationException e) { logger.warning("setCharterActive failed: " + e.getMessage()); }
    }

    public boolean releaseClaimVeto(String claimKey, UUID holderFactionId, UUID holderPlayerId) {
        if (!resolveVeto()) return false;
        try {
            Object v = vReleaseClaimVeto.invoke(factionsPlugin, claimKey, holderFactionId, holderPlayerId);
            return Boolean.TRUE.equals(v);
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** The charter id whose discovery currently vetoes this claim for this claimer, or null. */
    public String activeClaimVetoCharter(String claimKey, UUID claimerFactionId, UUID claimerPlayerId) {
        if (!resolveVeto()) return null;
        try {
            Object d = vActiveClaimVeto.invoke(factionsPlugin, claimKey, claimerFactionId, claimerPlayerId);
            if (d == null) return null;
            Object id = d.getClass().getMethod("charterId").invoke(d);
            return id == null ? "" : String.valueOf(id);
        } catch (ReflectiveOperationException e) { return null; }
    }

    /**
     * Register Crown's ONE war-declaration veto (the §C11 union
     * war-assent rule) with Factions. The handler returns a refusal
     * reason or null. Idempotent: re-registering replaces nothing —
     * the proxy is registered once per enable.
     */
    public void registerWarVeto(java.util.function.BiFunction<UUID, UUID, String> handler) {
        if (!resolveVeto() || warVetoProxy != null) return;
        try {
            Class<?> vetoClass = Class.forName("com.argutus.factions.logic.WarDeclarationVeto");
            warVetoProxy = java.lang.reflect.Proxy.newProxyInstance(
                    vetoClass.getClassLoader(), new Class<?>[]{vetoClass},
                    (proxy, method, args) -> {
                        if ("vetoReason".equals(method.getName()) && args != null && args.length == 2)
                            return handler.apply((UUID) args[0], (UUID) args[1]);
                        return null;
                    });
            vRegisterWarVeto.invoke(factionsPlugin, warVetoProxy);
            logger.info("Crown's union war-assent veto registered with Factions (§C11 R1 enforcement live).");
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("War-declaration veto registration failed: " + e.getMessage());
            warVetoProxy = null;
        }
    }

    /** First veto reason for a would-be declaration per Factions' own registry, or null when allowed. */
    public String warDeclarationVetoReason(UUID declarer, UUID target) {
        if (!resolveVeto()) return null;
        try {
            Object v = vWarVetoReason.invoke(factionsPlugin, declarer, target);
            return v == null ? null : String.valueOf(v);
        } catch (ReflectiveOperationException e) { return null; }
    }

    private boolean resolveTreasury(Object faction) {
        if (tBalance != null) return true;
        try {
            Object treasury = fTreasury.invoke(faction);
            if (treasury == null) return false;
            Class<?> ledger = treasury.getClass();
            tBalance = ledger.getMethod("balance");
            tDeposit = ledger.getMethod("deposit", double.class);
            tWithdraw = ledger.getMethod("withdraw", double.class);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    private static int rankLevel(Object rankEnum) {
        if (rankEnum == null) return 1;
        return switch (String.valueOf(rankEnum)) {
            case "LEADER" -> 3;
            case "OFFICER" -> 2;
            case "RECRUIT" -> 0;
            default -> 1; // MEMBER
        };
    }

    private FactionInfo info(Object faction) {
        if (faction == null) return null;
        try {
            double bal = 0;
            if (resolveTreasury(faction)) bal = ((Number) tBalance.invoke(fTreasury.invoke(faction))).doubleValue();
            Set<String> claims = new HashSet<>();
            if (fClaims.invoke(faction) instanceof Set<?> s) for (Object o : s) claims.add(String.valueOf(o));
            Map<String, Long> times = new HashMap<>();
            if (fClaimTimes.invoke(faction) instanceof Map<?, ?> mm) for (var e : mm.entrySet())
                if (e.getValue() instanceof Number n) times.put(String.valueOf(e.getKey()), n.longValue());
            Map<UUID, Integer> ranks = new HashMap<>();
            if (fMembers.invoke(faction) instanceof Map<?, ?> mm) for (var e : mm.entrySet()) {
                if (e.getKey() instanceof UUID u && e.getValue() != null)
                    ranks.put(u, rankLevel(memberRankField.get(e.getValue())));
            }
            String homeKey = null;
            if (fHasHome != null && Boolean.TRUE.equals(fHasHome.invoke(faction))) {
                String w = (String) fHomeWorld.invoke(faction);
                double x = ((Number) fHomeX.invoke(faction)).doubleValue();
                double z = ((Number) fHomeZ.invoke(faction)).doubleValue();
                homeKey = w + ":" + Math.floorDiv((int) Math.floor(x), 16) + ":" + Math.floorDiv((int) Math.floor(z), 16);
            }
            return new FactionInfo(
                    (UUID) fId.invoke(faction), (String) fName.invoke(faction), (String) fGov.invoke(faction),
                    (UUID) fLeader.invoke(faction), bal, claims, times, ranks,
                    ((Number) fCreatedAt.invoke(faction)).longValue(),
                    fCompositionStatus != null ? (String) fCompositionStatus.invoke(faction) : "",
                    fCompositionRace != null ? (String) fCompositionRace.invoke(faction) : null,
                    fCompositionShare != null ? ((Number) fCompositionShare.invoke(faction)).doubleValue() : 0,
                    homeKey);
        } catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo factionOf(UUID player) {
        if (!resolve()) return null;
        try { return info(factionOfMethod.invoke(manager, player)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo byId(UUID factionId) {
        if (!resolve() || factionId == null) return null;
        try { return info(byIdMethod.invoke(manager, factionId)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public List<FactionInfo> allFactions() {
        if (!available()) return List.of();
        try {
            Object all = allFactionsMethod.invoke(manager);
            List<FactionInfo> out = new ArrayList<>();
            if (all instanceof Map<?, ?> map) for (Object f : map.values()) { var i = info(f); if (i != null) out.add(i); }
            else if (all instanceof Collection<?> col) for (Object f : col) { var i = info(f); if (i != null) out.add(i); }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    /** All wars currently on the Factions books (ended wars are removed by Factions at peace). */
    public List<WarInfo> wars() {
        if (!available()) return List.of();
        try {
            Object wars = warsMethod.invoke(manager);
            if (!(wars instanceof Map<?, ?> map)) return List.of();
            List<WarInfo> out = new ArrayList<>();
            for (var e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                String[] parts = key.split("\\|");
                if (parts.length != 2) continue;
                UUID a, b;
                try { a = UUID.fromString(parts[0]); b = UUID.fromString(parts[1]); } catch (IllegalArgumentException ex) { continue; }
                Object wd = e.getValue();
                double sa = ((Number) warScoreFor.invoke(wd, key, a)).doubleValue();
                double sb = ((Number) warScoreFor.invoke(wd, key, b)).doubleValue();
                out.add(new WarInfo(a, b, warSince.getLong(wd), (String) warTypes.get(wd), sa, sb, warEndedAt.getLong(wd)));
            }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    public boolean atWarBetween(UUID a, UUID b) {
        for (WarInfo w : wars()) if (w.active() && ((w.a().equals(a) && w.b().equals(b)) || (w.a().equals(b) && w.b().equals(a)))) return true;
        return false;
    }

    public boolean isAtWar(UUID factionId) {
        for (WarInfo w : wars()) if (w.active() && (w.a().equals(factionId) || w.b().equals(factionId))) return true;
        return false;
    }

    public String relationBetween(UUID aId, UUID bId) {
        if (!resolve() || aId == null || bId == null) return "NEUTRAL";
        try {
            Object a = byIdMethod.invoke(manager, aId), b = byIdMethod.invoke(manager, bId);
            if (a == null || b == null) return "NEUTRAL";
            Object rel = relationMethod.invoke(manager, a, b);
            return rel == null ? "NEUTRAL" : String.valueOf(rel);
        } catch (ReflectiveOperationException e) { return "NEUTRAL"; }
    }

    public FactionInfo claimOwnerAt(Location loc) {
        // Crown works from claim sets; location lookup is not needed. Kept off deliberately.
        return null;
    }

    public double treasuryBalance(UUID factionId) {
        FactionInfo i = byId(factionId);
        return i == null ? 0 : i.treasuryBalance();
    }

    public boolean treasuryDeposit(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            tDeposit.invoke(fTreasury.invoke(faction), amount);
            saveMethod.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    public boolean treasuryWithdraw(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            Object t = fTreasury.invoke(faction);
            if (((Number) tBalance.invoke(t)).doubleValue() < amount) return false;
            Object result = tWithdraw.invoke(t, amount);
            saveMethod.invoke(manager);
            return !(result instanceof Boolean b) || b;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** Move money between treasuries; returns the amount actually moved (0 if the source cannot pay). */
    public double transfer(UUID fromId, UUID toId, double amount) {
        if (amount <= 0) return 0;
        double avail = treasuryBalance(fromId);
        double move = Math.min(amount, avail);
        if (move <= 0) return 0;
        if (!treasuryWithdraw(fromId, move)) return 0;
        if (!treasuryDeposit(toId, move)) {
            // 1.2.9 (code-quality pass, named fix): the make-whole
            // deposit back to the source is CHECKED — if it also
            // fails, the moved amount is stranded out of the source
            // treasury; log at SEVERE so staff can restore it by hand.
            if (!treasuryDeposit(fromId, move))
                logger.severe("Treasury transfer of " + move + " from " + fromId + " to " + toId
                        + " failed AND the refund to the source treasury also failed — the amount is stranded; staff must restore it by hand.");
            return 0;
        }
        return move;
    }

    // ------------------------------------------------------------------
    // §C11 constitution reads (Factions 1.4 constitution wave):
    // Faction#constitution() -> Constitution#amendments() of Amendment
    // records (article, text, via, at-millis). Crown reads the JUNIOR
    // partner's amendment ledger as the union-strain signal: decree-
    // class amendments are the sovereign ruling the junior by fiat.
    // ------------------------------------------------------------------

    public record AmendmentInfo(String article, String via, long atMillis) {}

    private Method fConstitution, cAmendments, cArchived, cSnapshot, cGovernment, cDocKind;
    private Method aArticle, aVia, aAt;
    private boolean constitutionTried, constitutionHardFailed;

    // 1.2.1: only SUCCESS or a genuine signature failure latches; a
    // transient invoke failure (faction/constitution mid-build) is
    // retried on the next read.
    private boolean resolveConstitution(Object faction) {
        if (constitutionTried) return fConstitution != null;
        try {
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            fConstitution = factionClass.getMethod("constitution");
            Object probe = fConstitution.invoke(faction);
            Class<?> constClass = Class.forName("com.argutus.factions.model.Constitution");
            cAmendments = constClass.getMethod("amendments");
            cArchived = constClass.getMethod("archived");
            cSnapshot = constClass.getMethod("snapshot");
            cGovernment = constClass.getMethod("government");
            cDocKind = constClass.getMethod("docKind");
            Object list = probe == null ? null : cAmendments.invoke(probe);
            if (list instanceof java.util.List<?> l && !l.isEmpty()) {
                Object a = l.get(0);
                aArticle = a.getClass().getMethod("article");
                aVia = a.getClass().getMethod("via");
                aAt = a.getClass().getMethod("at");
            }
            constitutionTried = true;
            return true;
        } catch (NoSuchMethodException | ClassNotFoundException e) {
            // Genuine: this Factions build has no constitution seam.
            logger.info("Factions constitution seam unavailable (" + e.getMessage() + ") - union strain reads no constitution signals.");
            fConstitution = null; constitutionTried = true; constitutionHardFailed = true;
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Transient (e.g. invoke against a still-building faction):
            // do NOT latch - the next read retries.
            logger.info("Factions constitution seam not ready (" + e.getMessage() + ") - will retry on next read.");
            fConstitution = null;
            return false;
        }
    }

    /** The faction's constitution amendments, oldest first; empty when Factions or the constitution is unavailable. */
    public List<AmendmentInfo> constitutionAmendments(UUID factionId) {
        if (!resolve() || factionId == null) return List.of();
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveConstitution(faction)) return List.of();
            Object constitution = fConstitution.invoke(faction);
            if (constitution == null) return List.of();
            Object list = cAmendments.invoke(constitution);
            if (!(list instanceof java.util.List<?> l)) return List.of();
            List<AmendmentInfo> out = new ArrayList<>();
            for (Object a : l) {
                if (a == null) continue;
                if (aArticle == null) { // lazy record-accessor resolution on first non-empty ledger
                    aArticle = a.getClass().getMethod("article");
                    aVia = a.getClass().getMethod("via");
                    aAt = a.getClass().getMethod("at");
                }
                out.add(new AmendmentInfo(String.valueOf(aArticle.invoke(a)), String.valueOf(aVia.invoke(a)),
                        ((Number) aAt.invoke(a)).longValue()));
            }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    /** "government/docKind" of the faction's live constitution ("" when unavailable) — for Crown's charter record. */
    public String constitutionSummary(UUID factionId) {
        if (!resolve() || factionId == null) return "";
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveConstitution(faction)) return "";
            Object constitution = fConstitution.invoke(faction);
            if (constitution == null) return "";
            return String.valueOf(cGovernment.invoke(constitution)) + "/" + String.valueOf(cDocKind.invoke(constitution));
        } catch (ReflectiveOperationException e) { return ""; }
    }

    /**
     * §C11 UNITED KINGDOM charter archive: append a snapshot of the
     * JUNIOR's constitution to the SENIOR constitution's archived list
     * (Constitution#archived — the same list Factions itself fills on
     * government change), then save. Must be called BEFORE
     * mergeFactions removes the junior record. Returns false when the
     * seam is unavailable; the caller then keeps Crown's own charter
     * record as the archive of record.
     */
    @SuppressWarnings("unchecked")
    public boolean archiveJuniorCharter(UUID juniorId, UUID seniorId) {
        if (!resolve() || juniorId == null || seniorId == null) return false;
        try {
            Object junior = byIdMethod.invoke(manager, juniorId);
            Object senior = byIdMethod.invoke(manager, seniorId);
            if (junior == null || senior == null || !resolveConstitution(junior)) return false;
            Object jc = fConstitution.invoke(junior), sc = fConstitution.invoke(senior);
            if (jc == null || sc == null) return false;
            Object snapshot = cSnapshot.invoke(jc);
            if (snapshot == null) return false;
            if (cArchived.invoke(sc) instanceof java.util.List list) {
                list.add(snapshot);
                saveMethod.invoke(manager);
                logger.info("United Kingdom: junior charter archived into the senior constitution's archive.");
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("United Kingdom charter archive failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * §C12.4 right 3 (economic path): transfer ONE claim chunk between
     * factions at the Factions level — the same live-collection
     * technique as the United Kingdom merge (claims + claim times move,
     * manager saved). Used by the charter buyout: the holder buys a
     * third party's claim over its discovered structure at its paid cost.
     */
    @SuppressWarnings("unchecked")
    public boolean transferClaim(String claimKey, UUID fromId, UUID toId) {
        if (!resolve() || claimKey == null || fromId == null || toId == null) return false;
        try {
            Object from = byIdMethod.invoke(manager, fromId);
            Object to = byIdMethod.invoke(manager, toId);
            if (from == null || to == null) return false;
            if (!(fClaims.invoke(from) instanceof Set fromClaims) || !(fClaims.invoke(to) instanceof Set toClaims)) return false;
            if (!fromClaims.contains(claimKey)) return false;
            fromClaims.remove(claimKey);
            toClaims.add(claimKey);
            if (fClaimTimes.invoke(from) instanceof Map fromTimes && fClaimTimes.invoke(to) instanceof Map toTimes) {
                Object t = fromTimes.remove(claimKey);
                toTimes.put(claimKey, t == null ? System.currentTimeMillis() : t);
            }
            saveMethod.invoke(manager);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("Charter claim transfer failed: " + e.getMessage());
            return false;
        }
    }

    /** The faction currently owning a claim key, or null (from live claim sets). */
    public UUID claimOwnerOf(String claimKey) {
        for (FactionInfo f : allFactions()) if (f.claims().contains(claimKey)) return f.id();
        return null;
    }

    /**
     * §C11 UNITED KINGDOM: merge the junior faction INTO the senior at the
     * Factions level — claims, members (senior's record wins on overlap),
     * treasury and home all move; the junior faction record is removed and
     * the manager saved. Caller (CrownManager) snapshots Crown state and
     * requires double leader confirmation before calling this.
     */
    @SuppressWarnings("unchecked")
    public boolean mergeFactions(UUID juniorId, UUID seniorId) {
        if (!resolve() || juniorId == null || seniorId == null || juniorId.equals(seniorId)) return false;
        try {
            Object junior = byIdMethod.invoke(manager, juniorId);
            Object senior = byIdMethod.invoke(manager, seniorId);
            if (junior == null || senior == null) return false;
            if (fClaims.invoke(junior) instanceof Set jClaims && fClaims.invoke(senior) instanceof Set sClaims)
                sClaims.addAll(jClaims);
            if (fClaimTimes.invoke(junior) instanceof Map jTimes && fClaimTimes.invoke(senior) instanceof Map sTimes)
                for (Object k : jTimes.keySet()) sTimes.putIfAbsent(k, jTimes.get(k));
            if (fMembers.invoke(junior) instanceof Map jMembers && fMembers.invoke(senior) instanceof Map sMembers) {
                // §C1/C11: the absorbed leader keeps a seat of rank - as an OFFICER
                // of the senior faction, never as a second LEADER-rank member.
                Object juniorLeader = fLeader.invoke(junior);
                Object leaderData = juniorLeader == null ? null : jMembers.get(juniorLeader);
                if (leaderData != null) {
                    Class<?> rankClass = Class.forName("com.argutus.factions.model.Rank");
                    Object officer = Enum.valueOf((Class<Enum>) rankClass, "OFFICER");
                    memberRankField.set(leaderData, officer);
                }
                for (Object k : jMembers.keySet()) sMembers.putIfAbsent(k, jMembers.get(k));
            }
            if (resolveTreasury(junior) && resolveTreasury(senior)) {
                Object jt = fTreasury.invoke(junior), st = fTreasury.invoke(senior);
                double bal = ((Number) tBalance.invoke(jt)).doubleValue();
                if (bal > 0) {
                    Object withdrew = tWithdraw.invoke(jt, bal);
                    Object deposited = Boolean.TRUE.equals(withdrew) ? tDeposit.invoke(st, bal) : Boolean.FALSE;
                    if (!Boolean.TRUE.equals(deposited))
                        logger.severe("United Kingdom merge: junior treasury " + bal
                                + " did not land in the senior treasury — staff must restore it by hand.");
                }
            }
            // No burned money (Tyler 2026-12-11): the junior's FIEF
            // FUNDS conserve to the senior realm under the same lords
            // (they vanished with the junior record before), and its
            // claim-lord map merges with senior-wins on overlap.
            try {
                Object jFiefs = junior.getClass().getMethod("fiefFunds").invoke(junior);
                java.lang.reflect.Method depositFief = senior.getClass().getMethod("depositFief", UUID.class, double.class);
                if (jFiefs instanceof Map<?, ?> fiefs) {
                    double moved = 0;
                    for (var e : fiefs.entrySet())
                        if (e.getKey() instanceof UUID lord && e.getValue() instanceof Number amt && amt.doubleValue() > 0) {
                            depositFief.invoke(senior, lord, amt.doubleValue());
                            moved += amt.doubleValue();
                        }
                    if (moved > 0) logger.info("United Kingdom merge: junior fief funds " + moved
                            + " conserved to the senior realm under their lords.");
                }
                Object jLords = junior.getClass().getMethod("claimLords").invoke(junior);
                Object sLords = senior.getClass().getMethod("claimLords").invoke(senior);
                if (jLords instanceof Map<?, ?> jl && sLords instanceof Map sl)
                    for (var e : jl.entrySet()) sl.putIfAbsent(e.getKey(), e.getValue());
            } catch (ReflectiveOperationException e) {
                logger.warning("United Kingdom merge: fief-fund conservation seam unavailable (" + e.getMessage()
                        + ") — junior fief funds may not have moved; check by hand.");
            }
            Object all = allFactionsMethod.invoke(manager);
            if (all instanceof Map<?, ?> map) ((Map<UUID, Object>) map).remove(juniorId);
            saveMethod.invoke(manager);
            logger.info("United Kingdom merge executed at the Factions level: " + juniorId + " into " + seniorId);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("United Kingdom Factions-level merge failed: " + e.getMessage());
            return false;
        }
    }
}
