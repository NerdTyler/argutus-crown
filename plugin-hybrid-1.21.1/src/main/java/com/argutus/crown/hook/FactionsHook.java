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
public final class FactionsHook {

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
    private boolean resolved, ok;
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

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (plugin == null) {
                logger.warning("ArgutusFactions not present - ArgutusCrown runs as a data-only shell "
                        + "(no factions to attach subjects/claims/exhaustion to).");
                return false;
            }
            manager = plugin.getClass().getMethod("manager").invoke(plugin);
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
            ok = true;
            logger.info("ArgutusFactions hooked - Crown grand-strategy layer live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFactions hook failed (" + e.getMessage() + ") - Crown runs as a data-only shell.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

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
        if (!treasuryDeposit(toId, move)) { treasuryDeposit(fromId, move); return 0; }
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
    private boolean constitutionTried;

    private boolean resolveConstitution(Object faction) {
        if (constitutionTried) return fConstitution != null;
        constitutionTried = true;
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
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.info("Factions constitution seam unavailable (" + e.getMessage() + ") - union strain reads no constitution signals.");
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
                if (bal > 0) { tWithdraw.invoke(jt, bal); tDeposit.invoke(st, bal); }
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
