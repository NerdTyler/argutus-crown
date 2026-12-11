package com.argutus.crown;

import com.argutus.crown.hook.CoreHook;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.hook.FaithHook;
import com.argutus.crown.hook.NpcsHook;
import com.argutus.crown.hook.SiblingHooks;
import com.argutus.crown.hook.HookRetryDriver;
import com.argutus.crown.hook.RetryableHook;
import com.argutus.crown.logic.ClaimMath;
import com.argutus.crown.logic.DayMath;
import com.argutus.crown.logic.CoalitionMath;
import com.argutus.crown.logic.CoreMath;
import com.argutus.crown.logic.ExhaustionMath;
import com.argutus.crown.logic.LeaderGate;
import com.argutus.crown.logic.LegitimacyMath;
import com.argutus.crown.logic.LibertyMath;
import com.argutus.crown.logic.MissionTrees;
import com.argutus.crown.logic.OccupationMath;
import com.argutus.crown.logic.UnionMath;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.CoalitionRec;
import com.argutus.crown.model.FabricationRec;
import com.argutus.crown.model.OccupationRec;
import com.argutus.crown.model.PayoutRec;
import com.argutus.crown.model.PretenderRec;
import com.argutus.crown.model.ProposalRec;
import com.argutus.crown.model.SubjectRec;
import com.argutus.crown.model.UnionRec;
import com.argutus.crown.logic.StandingMerge;
import com.argutus.crown.model.StandingRec;
import com.argutus.crown.store.CrownData;
import com.argutus.crown.store.CrownStore;
import com.argutus.crown.store.StandingsMigration;
import com.argutus.crown.store.StandingsStore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * ArgutusCrown's engine. §C0 LAW: everything here either happens TO a
 * faction or PAYS a faction — upkeep belongs to this Director, never to
 * a player's chore list. The daily cycle (04:00 Detroit, house watermark
 * pattern) runs: ownership/occupation observation, subject tribute +
 * liberty, war exhaustion, legitimacy derivation inputs, pretenders,
 * coalitions, claim renewal/expiry + fabrication completion, mission
 * evaluation, union re-tests, and the BlueMap layer refresh.
 *
 * Legitimacy (§C4) is DERIVED from CrownData.legitimacyEvents and
 * nothing else: this class appends ledger events only from observed
 * world state (successions, war outcomes, faith censure, mission
 * rewards, protection refusals) or the admin surface. There is no
 * setter, no grant command, no grind.
 *
 * Occupation (§C8) is SILENT: advanceOccupations() touches numbers
 * only — it has no notification path at all.
 */
public final class CrownManager {

    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final NpcsHook npcs;
    private final FaithHook faith;
    private final CoreHook core;
    private final com.argutus.crown.hook.BlueMapHook blueMap;
    private final SiblingHooks siblings;
    private final CharterEngine charters;
    private CrownStore store;
    private CrownData data;
    private HookRetryDriver hookDriver;
    // §C13: the shared standings shards + this server's last-synced
    // shard state per faction (the delta-merge baseline). Null/false
    // when the shared dir cannot be resolved - Crown then runs
    // local-only exactly as before the split, and says so in the log.
    private StandingsStore standings;
    private final Map<String, StandingRec> standingBaseline = new HashMap<>();

    // Transient (never persisted): United Kingdom double-confirmation window.
    private final Map<UUID, Long> unitePending = new HashMap<>(); // seniorId -> epoch day proposed

    public CrownManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, FaithHook faith,
                        CoreHook core, com.argutus.crown.hook.BlueMapHook blueMap, SiblingHooks siblings) {
        this.plugin = plugin;
        this.factions = factions;
        this.npcs = npcs;
        this.faith = faith;
        this.core = core;
        this.blueMap = blueMap;
        this.siblings = siblings;
        this.charters = new CharterEngine(this);
    }

    public void enable() {
        store = new CrownStore(plugin.getDataFolder());
        data = store.load();
        initStandings();
        if (!data.catchUpDone) catchUp();
        registerVetoes();
        refreshMapModes();
        // 1.2.1 (HIGH-1): the retry driver is the guaranteed later
        // caller for every hook - a target that finishes enabling
        // seconds/minutes after Crown now still connects, and a late
        // Factions/veto connect re-runs the deferred enable-time work
        // (catch-up baseline + veto registration) below.
        java.util.List<RetryableHook> hooks = new java.util.ArrayList<>();
        hooks.add(factions); hooks.add(factions.vetoHook());
        hooks.add(npcs); hooks.add(faith); hooks.add(core); hooks.add(blueMap);
        hooks.add(siblings.blockadesHook()); hooks.add(siblings.lettersHook()); hooks.add(siblings.artifactsHook());
        hookDriver = new HookRetryDriver(plugin, hooks,
                Math.max(1, cfgI("hooks.retry-interval-ticks", 300)),
                Math.max(1, cfgI("hooks.retry-max-attempts", 40)),
                this::onHookLateConnect);
        hookDriver.start(100L);
        retryPendingPayouts();
    }

    // ------------------------------------------------------------ no burned money (Tyler 2026-12-11)

    /** Pay a player's purse through Vault; false when no economy or the deposit failed. */
    public boolean payPlayerPurse(UUID player, double amount) {
        if (player == null || amount <= 0) return amount <= 0;
        try {
            var reg = Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            if (reg == null || reg.getProvider() == null) return false;
            return reg.getProvider().depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
        } catch (RuntimeException e) { return false; }
    }

    /** Queue a failed external credit for retry — never destroyed. Deduped on kind+target+amount+label. */
    public void queuePendingPayout(String kind, String targetKey, double amount, String label) {
        if (amount <= 0 || targetKey == null || targetKey.isBlank() || data == null) return;
        for (PayoutRec q : data.pendingPayouts)
            if ("PENDING".equals(q.state) && q.kind.equals(kind) && q.targetKey.equals(targetKey)
                    && Math.abs(q.amount - amount) < 0.001 && q.label.equals(label)) return;
        PayoutRec q = new PayoutRec();
        q.id = "P" + (++data.payoutSeq);
        q.kind = kind; q.targetKey = targetKey; q.amount = amount; q.label = label;
        data.pendingPayouts.add(q);
        save();
        plugin.getLogger().warning("External payout FAILED and was queued for retry (pending payout " + q.id + "): "
                + kind + " " + targetKey + " +" + (int) amount + " — " + label);
    }

    /** Retry every PENDING payout; successes marked PAID + persisted. Enable + daily cycle. */
    public void retryPendingPayouts() {
        if (data == null) return;
        boolean changed = false;
        for (PayoutRec q : data.pendingPayouts) {
            if (!"PENDING".equals(q.state)) continue;
            boolean paid = switch (q.kind) {
                case "TREASURY" -> {
                    try { yield factions.treasuryDeposit(UUID.fromString(q.targetKey), q.amount); }
                    catch (IllegalArgumentException e) { yield false; }
                }
                case "PLAYER" -> {
                    try { yield payPlayerPurse(UUID.fromString(q.targetKey), q.amount); }
                    catch (IllegalArgumentException e) { yield false; }
                }
                default -> false;
            };
            if (paid) {
                q.state = "PAID"; changed = true;
                plugin.getLogger().info("Pending payout " + q.id + " landed on retry: " + q.kind + " "
                        + q.targetKey + " +" + (int) q.amount + " — " + q.label);
            }
        }
        if (changed) save();
    }

    /**
     * Route a treasury charge to a named realm treasury (Tyler
     * 2026-12-11): debit payer, credit recipient, debit == credit.
     * A failed recipient credit refunds the payer; a failed refund
     * queues. Returns false (act must abort) when the charge could
     * not be routed — money never burns.
     */
    private boolean routeTreasuryCharge(UUID payer, UUID recipient, double cost, String label) {
        if (cost <= 0) return true;
        if (!factions.treasuryWithdraw(payer, cost)) return false;
        if (factions.treasuryDeposit(recipient, cost)) return true;
        if (!factions.treasuryDeposit(payer, cost))
            queuePendingPayout("TREASURY", payer.toString(), cost, label + " (refund)");
        return false;
    }

    /** §C11 R1 enforcement + §C12 R15 vetoes, install-order independent:
     *  register Crown's war-assent veto and re-register every live
     *  discovery veto with Factions (its registry is in-memory).
     *  Idempotent - safe to re-run when the hook late-connects. */
    public void registerVetoes() {
        factions.registerWarVeto((declarer, target) -> {
            if (canDeclareWarIndependently(declarer)) return null;
            UnionRec u = data.unionInvolving(declarer);
            return "Personal union: " + nameOf(declarer) + " is the junior partner of "
                    + (u == null ? "a union" : nameOf(u.senior))
                    + " and holds no sovereign's assent for a separate war (§C11).";
        });
        charters.reregisterVetoes();
    }

    /** Retry-driver late-connect callback: deferred enable-time work re-runs. */
    private void onHookLateConnect(String hookName) {
        if (hookName.startsWith("ArgutusFactions")) {
            if (!data.catchUpDone) catchUp();
            registerVetoes();
        }
    }

    public void disable() {
        if (hookDriver != null) hookDriver.stop();
        save();
    }

    public void save() {
        // §C13: every save first flushes the global standings through
        // the revision-checked shard merge, so the other server's
        // gains are pulled in (and ours pushed) on the same cadence
        // Crown already saves at.
        flushStandings();
        try { store.save(data); }
        catch (Exception e) { plugin.getLogger().warning("Crown save failed: " + e.getMessage()); }
    }

    // ------------------------------------------------------------------
    // §C13 standings shards: enable-time migration + runtime sync
    // ------------------------------------------------------------------

    /**
     * Resolve the shared standings dir (config standings.shared-dir,
     * relative to the server data root — the Faith §F15 pattern),
     * run the one-time migration when the local crown.yml still
     * carries globals and no marker stands, and adopt the shard
     * picture as this server's sync baseline. A second boot (marker
     * present, globals stripped) skips the migration entirely and
     * simply adopts the shards.
     */
    private void initStandings() {
        try {
            String dir = plugin.getConfig().getString("standings.shared-dir", "shared/crown-standings");
            File root = new File(dir);
            if (!root.isAbsolute())
                root = new File(plugin.getDataFolder().getParentFile().getParentFile(), dir);
            standings = new StandingsStore(root, plugin.getLogger());
            boolean migratedNow = false;

            if (!data.standingsMigrated && StandingsMigration.hasGlobals(data)) {
                // (a) Preserve the pre-shard local file BEFORE anything is stripped.
                File live = store.file();
                if (live.exists()) {
                    String stamp = java.time.LocalDateTime.now()
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                    File bak = new File(plugin.getDataFolder(), "crown.yml.bak-" + stamp + "-preshard");
                    java.nio.file.Files.copy(live.toPath(), bak.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    plugin.getLogger().info("ArgutusCrown §C13: pre-shard backup written to " + bak.getName());
                }
                // (b) Migrate / merge, logging every faction decision.
                List<String> report = StandingsMigration.run(data, standings,
                        line -> plugin.getLogger().info("ArgutusCrown §C13 migration: " + line));
                StandingsMigration.appendReportFile(plugin.getDataFolder(), report);
                // (c) Marker + stripped local file (CrownStore.save omits the global keys).
                data.standingsMigrated = true;
                migratedNow = true;
                plugin.getLogger().info("ArgutusCrown §C13: standings migration complete - "
                        + report.size() + " decision line(s); full report in shard-migration-report.txt");
            } else {
                // Already migrated (or a fresh install): adopt the shard picture.
                for (StandingRec r : standings.loadAll().values()) StandingsStore.apply(data, r);
                if (!data.standingsMigrated) {
                    data.standingsMigrated = true;
                    plugin.getLogger().info("ArgutusCrown §C13: no local globals to migrate - standings shards adopted, marker set.");
                }
            }
            standingBaseline.clear();
            for (StandingRec r : standings.loadAll().values()) standingBaseline.put(r.factionId, r.copy());
            // Persist the marker + stripped crown.yml NOW (direct
            // store write, not save(): the baselines were just set
            // from the shards, and memory already equals the shards,
            // so no flush may run against a stale baseline here).
            if (migratedNow) store.save(data);
            plugin.getLogger().info("ArgutusCrown §C13: standings shards ACTIVE at " + root
                    + " (" + standingBaseline.size() + " faction shard(s))");
        } catch (Exception e) {
            standings = null;
            plugin.getLogger().warning("ArgutusCrown §C13: standings shards UNAVAILABLE (" + e.getMessage()
                    + ") - running local-only; standings stay in crown.yml and the migration retries next boot.");
            data.standingsMigrated = false;
        }
    }

    /**
     * The runtime sync: for every faction this server knows (locally
     * or from its baseline), delta-merge the local standing onto the
     * shard's current state under the revision-checked write, then
     * fold the merged result back into memory and advance the
     * baseline. Factions that exist only in shards are adopted.
     * Called from save() and at the head of the daily cycle.
     */
    public void flushStandings() {
        if (standings == null || data == null) return;
        try {
            Set<String> ids = new HashSet<>();
            ids.addAll(StandingsStore.factionIdsOf(data));
            ids.addAll(standingBaseline.keySet());
            ids.addAll(standings.loadAll().keySet());
            for (String id : ids) {
                StandingRec local = StandingsStore.extract(data, id);
                StandingRec base = standingBaseline.getOrDefault(id, new StandingRec(id));
                StandingRec written = standings.update(id, disk -> StandingMerge.applyDelta(disk, base, local));
                if (written != null) {
                    StandingsStore.apply(data, written);
                    standingBaseline.put(id, written.copy());
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("ArgutusCrown §C13: standings flush failed (" + e.getMessage()
                    + ") - local state kept; the next save retries.");
        }
    }

    public CrownData data() { return data; }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public FaithHook faith() { return faith; }
    public CoreHook core() { return core; }
    public SiblingHooks siblings() { return siblings; }
    public CharterEngine charters() { return charters; }
    public JavaPlugin plugin() { return plugin; }

    /** Config read for sibling classes in this package (the engine). */
    double cfgOf(String path, double def) { return cfg(path, def); }
    int cfgIOf(String path, int def) { return cfgI(path, def); }

    /** 1.2.1 (MED-14): the Crown day is the Detroit day with the
     *  04:00 reset the daily scheduler uses - NOT a UTC epoch-day. */
    public static long today() { return DayMath.today(); }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }
    private int cfgI(String path, int def) { return plugin.getConfig().getInt(path, def); }

    // ------------------------------------------------------------------
    // First-run catch-up (install-order independence): baseline the world
    // as it stands — no occupations, no infamy for history we didn't see;
    // cores computed from current holdings + demographics; mission trees
    // assigned by government.
    // ------------------------------------------------------------------
    private void catchUp() {
        // 1.2.1 (HIGH-3): catchUpDone is set ONLY after the hook-dependent
        // work actually ran. A dead Factions hook leaves it false and the
        // baseline is retried on a later boot / late connect.
        if (!factions.available()) {
            plugin.getLogger().warning("ArgutusCrown catch-up deferred: ArgutusFactions unavailable - "
                    + "baseline will run when the hook connects (catchUpDone stays false).");
            return;
        }
        long now = today();
        for (FactionsHook.FactionInfo f : factions.allFactions()) {
            for (String key : f.claims()) data.lastOwner.put(key, f.id().toString());
            data.leaderHistory.put(f.id().toString(), String.valueOf(f.leader()));
            data.leaderSince.put(f.id().toString(), now);
            if (data.missionTreeOf(f.id()).isEmpty())
                data.setMissionState(f.id(), "statehood", List.of());
        }
        recomputeCores(factions.allFactions(), now);
        data.catchUpDone = true;
        save();
        plugin.getLogger().info("ArgutusCrown catch-up: baselined " + factions.allFactions().size()
                + " factions, " + data.cores.size() + " cores recognised from current holdings.");
    }

    // ------------------------------------------------------------------
    // Derived reads (public API surface backs onto these)
    // ------------------------------------------------------------------
    public double legitimacy(UUID factionId) {
        return LegitimacyMath.derive(cfg("legitimacy.base", 50), data.legitimacyEventsOf(factionId),
                today(), cfg("legitimacy.half-life-days", 30), 0, 100);
    }

    public String legitimacyBand(UUID factionId) { return LegitimacyMath.band(legitimacy(factionId)); }

    public double exhaustionOf(UUID factionId) { return data.exhaustion.getOrDefault(factionId.toString(), 0.0); }
    public double infamyOf(UUID factionId) { return data.infamy.getOrDefault(factionId.toString(), 0.0); }
    public double prestigeOf(UUID factionId) { return data.prestige.getOrDefault(factionId.toString(), 0.0); }

    /** Prestige is Crown's reward currency — other systems pay it in (e.g. Faith's cure bonus). */
    public void addPrestige(UUID factionId, double amount, String why) {
        if (factionId == null || amount == 0) return;
        data.prestige.merge(factionId.toString(), amount, Double::sum);
        save();
    }

    public String nameOf(UUID factionId) {
        FactionsHook.FactionInfo f = factions.byId(factionId);
        return f == null ? String.valueOf(factionId).substring(0, 8) : f.name();
    }

    /** The one notification path. Used ONLY for events that happen TO a
     *  leader (diplomacy answers, demands, coalitions forming against
     *  them) or payments TO them (mission rewards) — never for upkeep,
     *  and never from the occupation module (§C8). */
    public void notifyLeader(UUID factionId, String message) {
        FactionsHook.FactionInfo f = factions.byId(factionId);
        if (f == null || f.leader() == null) return;
        Player p = Bukkit.getPlayer(f.leader());
        if (p != null) p.sendMessage("§6[Crown] §f" + message);
    }

    private void notifyOnline(UUID playerId, String message) {
        Player p = Bukkit.getPlayer(playerId);
        if (p != null) p.sendMessage("§6[Crown] §f" + message);
    }

    // ------------------------------------------------------------------
    // Scheduler: minute-check against the Detroit daily watermark + the
    // map refresh cadence.
    // ------------------------------------------------------------------
    public void startScheduler() {
        long mapTicks = Math.max(1, cfgI("map.refresh-minutes", 10)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshMapModes, mapTicks, mapTicks);
        // The political layer is LIVE: territory follows claims within a
        // minute of any claim/unclaim/transfer — no restart, no daily wait.
        long polTicks = Math.max(10, cfgI("map.political-refresh-seconds", 60)) * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try { refreshPoliticalLayer(); } catch (Exception e) {
                plugin.getLogger().warning("Political layer refresh failed: " + e.getMessage());
            }
        }, polTicks, polTicks);
        // §C12 discovery polling (throttled; query-first, locate fallback).
        long pollTicks = Math.max(20, cfgI("charters.poll-seconds", 10)) * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try { charters.pollDiscoveries(); } catch (Exception e) {
                plugin.getLogger().warning("Charter discovery poll failed: " + e.getMessage());
            }
        }, pollTicks, pollTicks);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                ZoneId zone = ZoneId.of(plugin.getConfig().getString("timezone", "America/Detroit"));
                LocalTime reset = LocalTime.parse(plugin.getConfig().getString("daily-reset-time", "04:00"));
                var now = java.time.ZonedDateTime.now(zone);
                String todayStr = LocalDate.now(zone).toString();
                // 1.2.1 (MED-7): the watermark is stamped INSIDE
                // runDaily, only after the cycle body succeeds - never
                // before the work.
                if (!todayStr.equals(data.lastDailyDate) && !now.toLocalTime().isBefore(reset)) {
                    runDaily();
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Crown daily check failed: " + e.getMessage());
            }
        }, 1200L, 1200L);
    }

    // ------------------------------------------------------------------
    // THE DAILY CYCLE
    // ------------------------------------------------------------------
    /**
     * Runs the daily cycle. Returns true only when the body actually
     * ran to completion; the {@code lastDailyDate} watermark is stamped
     * (and saved) ONLY on success (1.2.1, MED-7) - a dead Factions hook
     * or an exception mid-cycle leaves the day unmarked so it retries
     * on the next minute-check / boot instead of being skipped forever.
     */
    public boolean runDaily() {
        if (!factions.available()) {
            plugin.getLogger().warning("ArgutusCrown daily cycle deferred: ArgutusFactions unavailable (day NOT marked done).");
            return false;
        }
        try {
            return runDailyBody();
        } catch (Exception e) {
            plugin.getLogger().warning("ArgutusCrown daily cycle FAILED (" + e.getMessage()
                    + ") - day NOT marked done; it will retry.");
            return false;
        }
    }

    private boolean runDailyBody() {
        flushStandings();   // §C13: judge the day on the merged cross-server standings picture
        long now = today();
        List<FactionsHook.FactionInfo> all = factions.allFactions();
        Map<UUID, FactionsHook.FactionInfo> byId = new HashMap<>();
        for (var f : all) byId.put(f.id(), f);

        observeOwnership(all, byId, now);      // occupations, historical claims, seizure infamy, cores
        observeWars(all, byId, now);           // exhaustion accrual/recovery, victory/defeat events
        observeSuccessions(all, now);          // legitimacy inputs + union re-tests + claimant pool
        processSubjects(all, byId, now);       // tribute, liberty, demands, rebellion, integration, protection duty
        processLegitimacyWeekly(all, now);     // reign + faith sanction/censure weekly inputs
        processPretenders(all, byId, now);     // emergence + strength drift
        processCoalitions(all, byId, now);     // formation + exit
        processClaims(all, byId, now);         // presence renewal, expiry, holy-site claims, fabrication completion
        charters.daily(now);                   // §C12: charter expiry, discovery-claim lapse, veto upkeep
        retryPendingPayouts();                 // no burned money: queued credits retry daily
        for (var f : all) evaluateMissions(f, now);
        processUnions(all, byId, now);         // strain re-tests, dissolution
        // Infamy decay
        double decay = cfg("infamy.decay-per-day", 0.5);
        data.infamy.replaceAll((k, v) -> Math.max(0, v - decay));
        refreshMapModes();
        // Watermark LAST: the day counts as done only now that the body succeeded.
        ZoneId zone = ZoneId.of(plugin.getConfig().getString("timezone", "America/Detroit"));
        data.lastDailyDate = LocalDate.now(zone).toString();
        save();
        plugin.getLogger().info("ArgutusCrown daily cycle complete (day " + now + ").");
        return true;
    }

    // ---- ownership observation: occupations are born here, silently ----
    private void observeOwnership(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        Map<String, String> current = new HashMap<>();
        for (var f : all) for (String key : f.claims()) current.put(key, f.id().toString());

        // Claims that changed hands
        for (var e : current.entrySet()) {
            String key = e.getKey(), newOwner = e.getValue();
            String oldOwner = data.lastOwner.get(key);
            if (oldOwner == null || oldOwner.equals(newOwner)) continue;
            UUID oldId = parseUuid(oldOwner), newId = parseUuid(newOwner);
            if (oldId == null || newId == null) continue;
            // The old holder lost it: remember for historical claims.
            data.lostClaims.removeIf(l -> l.startsWith(oldOwner + "|" + key + "|"));
            data.lostClaims.add(oldOwner + "|" + key + "|" + now);
            // An occupation is born (SILENT — no notification path exists here).
            var newInfo = byId.get(newId);
            var oldInfo = byId.get(oldId);
            double foreignness = foreignness(oldInfo, newInfo);
            OccupationRec existing = data.occupationAt(key);
            if (existing == null) data.occupations.add(new OccupationRec(key, newId, oldId, foreignness, now));
            else { existing.holder = newId; existing.previousOwner = oldId; existing.settling = 0; existing.foreignness = foreignness; existing.sinceDay = now; }
            // Seizure infamy for the taker.
            data.infamy.merge(newOwner, cfg("infamy.claim-seizure", 6), Double::sum);
            // A claim the taker held diplomatically is fulfilled by possession.
            data.claims.removeIf(c -> c.holder.equals(newId) && c.claimKey.equals(key));
            // §C12.4 right 1: a chartered holder taking land inside its
            // region earns the claim discount (rebate from the fund).
            charters.discountRebateFor(newId, key);
        }
        // Claims that vanished entirely (unclaimed): old holder remembers them too.
        for (var e : new ArrayList<>(data.lastOwner.entrySet())) {
            if (current.containsKey(e.getKey())) continue;
            data.lostClaims.removeIf(l -> l.startsWith(e.getValue() + "|" + e.getKey() + "|"));
            data.lostClaims.add(e.getValue() + "|" + e.getKey() + "|" + now);
            data.occupations.removeIf(o -> o.claimKey.equals(e.getKey()));
        }
        data.lastOwner.clear();
        data.lastOwner.putAll(current);
        advanceOccupations(byId, now);
        recomputeCores(all, now);
    }

    /** §C8: settling advances; garrison/tax effects are computed on read.
     *  This method intentionally has NO access to any notification —
     *  occupation never pings anybody, ever. */
    private void advanceOccupations(Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        double baseRate = cfg("occupation.base-settle-rate", 1.2);
        data.occupations.removeIf(o -> {
            var holder = byId.get(o.holder);
            if (holder == null) return true;                       // holder gone: record moot
            if (!holder.claims().contains(o.claimKey)) return true; // lost again: observeOwnership rebirths it
            boolean atWar = factions.isAtWar(o.holder);
            double coShare = holder.compositionShare();
            boolean institutions = faith.templeClaimKeysOfFaction(o.holder).contains(o.claimKey);
            boolean core = isCore(o.holder, o.claimKey);
            double delta = OccupationMath.dailyDelta(o.foreignness, core, coShare, institutions, atWar, false, baseRate);
            // A diplomatic claim by the holder on this very claim settles it faster (reduced friction, §C2).
            for (ClaimRec c : data.claims) if (c.holder.equals(o.holder) && c.claimKey.equals(o.claimKey)) { delta *= 1.25; break; }
            o.settling = Math.min(100, o.settling + delta);
            return o.settling >= 100; // fully settled: the record retires, the claim is simply theirs
        });
    }

    private double foreignness(FactionsHook.FactionInfo oldF, FactionsHook.FactionInfo newF) {
        if (oldF == null || newF == null) return 0.5;
        double raceDist;
        if (oldF.compositionRace() == null || newF.compositionRace() == null) raceDist = 0.35;
        else raceDist = oldF.compositionRace().equalsIgnoreCase(newF.compositionRace()) ? 0.0 : 0.7;
        String fa = faith.stateFaithOf(oldF.id()), fb = faith.stateFaithOf(newF.id());
        double faithDist = (fa.isEmpty() || fb.isEmpty()) ? 0.3 : (fa.equals(fb) ? 0.0 : 0.7);
        return Math.max(0, Math.min(1, 0.5 * raceDist + 0.5 * faithDist));
    }

    public boolean isCore(UUID factionId, String claimKey) {
        String prefix = factionId + "|" + claimKey + "|";
        for (String line : data.cores) if (line.startsWith(prefix)) return true;
        return false;
    }

    private void recomputeCores(List<FactionsHook.FactionInfo> all, long now) {
        List<String> cores = new ArrayList<>();
        long coreDays = cfgI("cores.days", 90);
        double coreShare = cfg("cores.share", 0.5);
        for (var f : all) {
            for (String key : f.claims()) {
                Long since = f.claimTimes().get(key);
                if (since == null) continue;
                long heldDays = now - DayMath.epochDayOfMillis(since);
                double share = f.compositionShare();
                if (CoreMath.isCore(heldDays, share, coreDays, coreShare))
                    cores.add(f.id() + "|" + key + "|" + DayMath.epochDayOfMillis(since) + "|" + share);
            }
        }
        data.cores.clear();
        data.cores.addAll(cores);
    }

    // ---- wars: exhaustion + outcomes ----
    private void observeWars(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        List<FactionsHook.WarInfo> wars = factions.wars();
        Set<String> livePairs = new HashSet<>();
        Map<String, double[]> liveScores = new HashMap<>();
        for (var w : wars) {
            if (!w.active()) continue;
            String pair = pairKey(w.a(), w.b());
            livePairs.add(pair);
            liveScores.put(pair, new double[]{w.scoreFor(w.a()), w.scoreFor(w.b())});
            long warStartDay = DayMath.epochDayOfMillis(w.since());
            accrueExhaustion(w.a(), w.b(), warStartDay, now);
            accrueExhaustion(w.b(), w.a(), warStartDay, now);
        }
        // Wars that ended since the last cycle: book victory/defeat from last seen scores.
        for (String line : new ArrayList<>(data.warWatch)) {
            String[] p = line.split("\\|", 4);
            if (p.length < 4) continue;
            String pair = p[0] + "|" + p[1];
            if (livePairs.contains(pair)) continue;
            UUID a = parseUuid(p[0]), b = parseUuid(p[1]);
            if (a == null || b == null) continue;
            double sa = parseD(p[2]), sb = parseD(p[3]);
            String booked = pair + "|" + System.currentTimeMillis();
            if (data.warsEnded.stream().noneMatch(x -> x.startsWith(pair + "|"))) {
                if (sa > sb) {
                    data.addLegitimacyEvent(a, now, cfg("legitimacy.victory-delta", 6), "VICTORY", "war against " + nameOf(b) + " ended in victory");
                    data.addLegitimacyEvent(b, now, cfg("legitimacy.defeat-delta", -5), "DEFEAT", "war against " + nameOf(a) + " ended in defeat");
                } else if (sb > sa) {
                    data.addLegitimacyEvent(b, now, cfg("legitimacy.victory-delta", 6), "VICTORY", "war against " + nameOf(a) + " ended in victory");
                    data.addLegitimacyEvent(a, now, cfg("legitimacy.defeat-delta", -5), "DEFEAT", "war against " + nameOf(b) + " ended in defeat");
                }
                data.warsEnded.add(booked);
            }
            data.warDeclarations.remove(pair); // the §L7.2 verdict cache belongs to the war, not the pair forever
        }
        data.warWatch.clear();
        for (var e : liveScores.entrySet()) {
            String[] ab = e.getKey().split("\\|");
            data.warWatch.add(ab[0] + "|" + ab[1] + "|" + e.getValue()[0] + "|" + e.getValue()[1]);
        }
        // Peace recovery for everyone not at war.
        Set<UUID> atWar = new HashSet<>();
        for (var w : wars) if (w.active()) { atWar.add(w.a()); atWar.add(w.b()); }
        for (var f : all) if (!atWar.contains(f.id())) {
            double cur = exhaustionOf(f.id());
            if (cur > 0) data.exhaustion.put(f.id().toString(),
                    ExhaustionMath.recover(cur, cfg("exhaustion.recovery-per-day", 2.5)));
        }
    }

    private void accrueExhaustion(UUID me, UUID enemy, long warStartDay, long now) {
        // Occupied home claims: claims I lost to this enemy since the war began.
        int occupied = 0;
        for (String line : data.lostClaims) {
            String[] p = line.split("\\|", 3);
            if (p.length < 3 || !p[0].equals(me.toString())) continue;
            long lostDay = parseL(p[2]);
            String ownerNow = data.lastOwner.get(p[1]);
            if (lostDay >= warStartDay && enemy.toString().equals(ownerNow)) occupied++;
        }
        double myScore = 0, enemyScore = 0;
        for (var w : factions.wars()) if (w.active() && ((w.a().equals(me) && w.b().equals(enemy)) || (w.a().equals(enemy) && w.b().equals(me)))) {
            myScore = w.scoreFor(me); enemyScore = w.scoreFor(enemy);
        }
        double deficit = Math.max(0, enemyScore - myScore);
        // Phase 10 terms: Blockades §B6 pressure (served, tolerant — 0
        // when Blockades is absent) and the Letters §L7.2 declaration
        // modifier (the declarer's accrual scaled for the verdict's
        // first war days; Letters computes the verdict, Crown consumes).
        double cur = exhaustionOf(me);
        double next = ExhaustionMath.accrue(cur, cfg("exhaustion.base-per-war-day", 1.2),
                occupied, cfg("exhaustion.occupied-home-per-claim", 0.6),
                deficit, cfg("exhaustion.score-deficit-factor", 0.05), cfg("exhaustion.max", 100),
                cfg("exhaustion.blockade-per-day", 0.8), siblings.blockadePressureOf(me));
        String decl = warDeclarationFor(me, enemy, warStartDay);
        if (decl != null) {
            String[] p = decl.split("\\|", 4);
            if (p.length == 4 && p[0].equals(me.toString())) {
                double factor = ExhaustionMath.declarationFactor(now - warStartDay,
                        parseD(p[1]), (int) parseL(p[2]));
                next = ExhaustionMath.scaleAccrual(cur, next, factor);
            }
        }
        data.exhaustion.put(me.toString(), next);
    }

    /**
     * The consumed Letters §L7.2 verdict for a war pair, cached in
     * CrownData.warDeclarations as "declarer|factor|days|warStartDay".
     * Resolution asks Letters (through SiblingHooks) in both directions
     * once per war; a guaranteed channel's empty package (R61) caches as
     * no modifier. Returns the cached line or null.
     */
    private String warDeclarationFor(UUID a, UUID b, long warStartDay) {
        String pair = pairKey(a, b);
        String cached = data.warDeclarations.get(pair);
        if (cached != null) return cached.isEmpty() ? null : cached;
        var verdict = siblings.declarationVerdictFor(a, b);
        UUID declarer = a;
        if (verdict.days() <= 0 && verdict.factor() >= 1.0) {
            var reverse = siblings.declarationVerdictFor(b, a);
            if (reverse.days() > 0 || reverse.factor() < 1.0) { verdict = reverse; declarer = b; }
        }
        if (verdict.days() <= 0 || verdict.factor() >= 1.0) {
            data.warDeclarations.put(pair, "");
            return null;
        }
        String line = declarer + "|" + verdict.factor() + "|" + verdict.days() + "|" + warStartDay;
        data.warDeclarations.put(pair, line);
        return line;
    }

    // ---- successions: legitimacy inputs, claimant pool, union re-tests ----
    private void observeSuccessions(List<FactionsHook.FactionInfo> all, long now) {
        for (var f : all) {
            String key = f.id().toString();
            String known = data.leaderHistory.get(key);
            String current = String.valueOf(f.leader());
            if (known == null) {
                data.leaderHistory.put(key, current);
                data.leaderSince.put(key, now);
                continue;
            }
            if (!known.equals(current)) {
                UUID oldLeader = parseUuid(known);
                if (factions.isAtWar(f.id()))
                    data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.violent-succession-delta", -10),
                            "SUCCESSION", "the crown changed hands mid-war");
                else
                    data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.smooth-succession-delta", 4),
                            "SUCCESSION", "a smooth succession");
                if (oldLeader != null)
                    data.claimantPool.add(f.id() + "|" + oldLeader + "|FORMER_LEADER|" + now);
                data.leaderHistory.put(key, current);
                data.leaderSince.put(key, now);
                // The coronation moment: Crown calls Artifacts'
                // REGALIA_ENTHRONED mapping for the new ruler (§A5.1b —
                // Artifacts files the legitimacy event back through
                // Crown's own append API when regalia answers).
                siblings.notifyRegaliaEnthroned(f.id(), "succession in " + f.name());
                unionRetest(f.id(), now);
            }
        }
    }

    private void processLegitimacyWeekly(List<FactionsHook.FactionInfo> all, long now) {
        for (var f : all) {
            String markKey = "weekly:" + f.id();
            long last = data.weeklyMarks.getOrDefault(markKey, -1L);
            if (last >= 0 && now - last < 7) continue;
            data.weeklyMarks.put(markKey, now);
            if (last < 0) continue; // first sighting: set the mark, book nothing
            data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.reign-week-delta", 1),
                    "REIGN", "another week of continuous rule");
            String sf = faith.stateFaithOf(f.id());
            if (!sf.isEmpty()) {
                double censure = faith.censurePressure(f.id());
                if (censure > 10)
                    data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.faith-censure-delta", -6),
                            "FAITH", faith.religionName(sf) + " censures the crown");
                else
                    data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.faith-sanction-delta", 3),
                            "FAITH", faith.religionName(sf) + " blesses the crown");
            }
            PretenderRec p = data.activePretenderOf(f.id());
            if (p != null) {
                data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.pretender-present-delta", -4),
                        "PRETENDER", p.claimantName + " presses a rival claim");
                if (p.strength >= cfg("legitimacy.pretenders.defection-threshold", 80))
                    data.addLegitimacyEvent(f.id(), now, cfg("legitimacy.pretenders.defection-legitimacy-delta", -3),
                            "PRETENDER", "officers waver toward " + p.claimantName);
            }
        }
    }

    // ---- subjects ----
    private double strengthOf(FactionsHook.FactionInfo f) {
        int citizens = npcs.citizensOf(f.id());
        return f.claimCount() * 10.0 + f.memberCount() * 5.0 + citizens * 2.0 + Math.min(50, f.treasuryBalance() / 20.0);
    }

    private double tributeFor(String type, int subjectClaims) {
        double base = switch (type) {
            case "TRIBUTARY" -> cfg("subjects.tribute-base-tributary", 40);
            case "PUPPET" -> cfg("subjects.tribute-base-puppet", 15);
            default -> cfg("subjects.tribute-base-vassal", 25);
        };
        return base + cfg("subjects.tribute-per-claim", 2) * subjectClaims;
    }

    private void processSubjects(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        double demandAt = cfg("subjects.liberty.demand-threshold", 60);
        double rebelAt = cfg("subjects.liberty.rebellion-threshold", 85);
        for (SubjectRec rec : new ArrayList<>(data.subjects)) {
            if ("ENDED".equals(rec.status)) continue;
            var subject = byId.get(rec.subject);
            var overlord = byId.get(rec.overlord);
            if (subject == null || overlord == null) { rec.status = "ENDED"; continue; }

            // Protection duty (§C1): a subject at war whose overlord will not come.
            if (!UnionMath.exemptFromSubjectObligations(rec.type)) checkProtectionDuty(rec, subject, now);

            if ("REBELLING".equals(rec.status)) {
                if (now - rec.rebellionStartDay >= cfgI("subjects.liberty.rebellion-grace-days", 3)) {
                    rec.status = "ENDED";
                    addPrestige(rec.subject, cfg("rewards.independence-prestige", 10), "independence");
                    core.annals("INDEPENDENCE", nameOf(rec.subject) + " throws off the yoke of " + nameOf(rec.overlord) + ".");
                    notifyLeader(rec.subject, "Your people are free of " + nameOf(rec.overlord) + ". Independence is yours.");
                    notifyLeader(rec.overlord, nameOf(rec.subject) + " has won its independence. The subject is lost.");
                }
                continue; // no tribute from a rebelling subject
            }

            // Integration completion (§C1)
            if (rec.integrationStartDay >= 0) {
                if (rec.libertyDesire >= demandAt) {
                    rec.integrationStartDay = -1;
                    notifyLeader(rec.overlord, "Integration of " + nameOf(rec.subject) + " stalls — the subject is no longer willing.");
                } else if (now - rec.integrationStartDay >= cfgI("subjects.integration-days", 30)) {
                    integrate(rec, now);
                    continue;
                }
            }

            // Tribute (auto-transferred; DEMANDING subjects pay half until heard)
            if (!UnionMath.exemptFromSubjectObligations(rec.type)) {
                rec.tributeDaily = tributeFor(rec.type, subject.claimCount());
                double due = "DEMANDING".equals(rec.status) ? rec.tributeDaily / 2.0 : rec.tributeDaily;
                double moved = factions.transfer(rec.subject, rec.overlord, due);
                rec.arrears = Math.max(0, rec.arrears + (due - moved));
            }

            // Liberty desire (§C1) — unions are held by a person, not by fear of exit
            if (!UnionMath.exemptFromSubjectObligations(rec.type)) {
                double burden = rec.tributeDaily / (rec.tributeDaily + subject.treasuryBalance() * 0.1 + 10.0);
                String sfA = faith.stateFaithOf(rec.subject), sfB = faith.stateFaithOf(rec.overlord);
                double kinship = 0.1;
                if (!sfA.isEmpty() && sfA.equals(sfB)) kinship = 0.6;
                if (subject.governmentId() != null && subject.governmentId().equalsIgnoreCase(overlord.governmentId()))
                    kinship = Math.max(kinship, 0.4);
                if (kinship == 0.6 && subject.governmentId() != null && subject.governmentId().equalsIgnoreCase(overlord.governmentId()))
                    kinship = 0.8;
                double desire = LibertyMath.desire(strengthOf(subject), strengthOf(overlord), legitimacy(rec.overlord),
                        burden, kinship,
                        cfg("subjects.liberty.weight-strength", 0.45), cfg("subjects.liberty.weight-legitimacy", 0.25),
                        cfg("subjects.liberty.weight-burden", 0.20), cfg("subjects.liberty.weight-kinship", 0.10));
                if ("PUPPET".equals(rec.type)) desire *= 0.8;
                rec.libertyDesire = desire;

                if (desire >= rebelAt) {
                    rec.status = "REBELLING";
                    rec.rebellionStartDay = now;
                    core.annals("REBELLION", nameOf(rec.subject) + " rises against its overlord " + nameOf(rec.overlord) + ".");
                    notifyLeader(rec.overlord, nameOf(rec.subject) + " REBELS. Release it, or re-assert control within "
                            + cfgI("subjects.liberty.rebellion-grace-days", 3) + " days (/crown subjects).");
                    notifyLeader(rec.subject, "Your people rise against " + nameOf(rec.overlord) + ". Hold out and freedom is yours.");
                } else if (desire >= demandAt && "ACTIVE".equals(rec.status)) {
                    rec.status = "DEMANDING";
                    notifyLeader(rec.overlord, nameOf(rec.subject) + " issues demands — tribute halves while its liberty desire burns. "
                            + "Ease the burden, release it, or let it cool.");
                } else if (desire < demandAt - 10 && "DEMANDING".equals(rec.status)) {
                    rec.status = "ACTIVE";
                }
            }
        }
    }

    private void checkProtectionDuty(SubjectRec rec, FactionsHook.FactionInfo subject, long now) {
        for (var w : factions.wars()) {
            if (!w.active()) continue;
            UUID enemy = null;
            if (w.a().equals(rec.subject)) enemy = w.b();
            else if (w.b().equals(rec.subject)) enemy = w.a();
            if (enemy == null || enemy.equals(rec.overlord)) continue;
            long warDay = DayMath.epochDayOfMillis(w.since());
            if (now - warDay < 3) continue; // the overlord gets time to answer the call
            if (factions.atWarBetween(rec.overlord, enemy)) continue; // call answered
            String marker = "(war day " + warDay + ")";
            boolean booked = data.legitimacyEvents.stream().anyMatch(l ->
                    l.startsWith(rec.overlord + "|") && l.contains("PROTECTION_REFUSAL") && l.contains(marker));
            if (booked) continue;
            addPrestige(rec.overlord, -cfg("subjects.protection.refusal-prestige-cost", 10), "protection refused");
            data.addLegitimacyEvent(rec.overlord, now, cfg("subjects.protection.refusal-legitimacy-delta", -8),
                    "PROTECTION_REFUSAL", "refused " + nameOf(rec.subject) + "'s call against " + nameOf(enemy) + " " + marker);
            core.annals("PROTECTION_REFUSAL", nameOf(rec.overlord) + " refused to defend its subject "
                    + nameOf(rec.subject) + " against " + nameOf(enemy) + ".");
        }
    }

    private void integrate(SubjectRec rec, long now) {
        UUID subject = rec.subject, overlord = rec.overlord;
        if (!factions.mergeFactions(subject, overlord)) {
            rec.integrationStartDay = -1;
            plugin.getLogger().warning("Integration of " + subject + " into " + overlord + " failed at the Factions level; subject record kept.");
            return;
        }
        rec.status = "ENDED";
        rec.integrationStartDay = -1;
        for (ClaimRec c : data.claims) if (c.holder.equals(subject)) c.holder = overlord;
        for (SubjectRec s : data.subjects) if (s.overlord.equals(subject) && !"ENDED".equals(s.status)) s.overlord = overlord;
        data.infamy.merge(overlord.toString(), cfg("infamy.integration", 4), Double::sum);
        core.annals("INTEGRATION", nameOf(overlord) + " integrates its subject " + nameOf(subject)
                + ". Its people keep their homes; its leader takes a seat of rank.");
    }

    // ---- pretenders ----
    private void processPretenders(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        double threshold = cfg("legitimacy.pretenders.emerge-threshold", 35);
        for (var f : all) {
            double leg = legitimacy(f.id());
            PretenderRec p = data.activePretenderOf(f.id());
            if (p != null) {
                if (leg < threshold) p.strength = Math.min(100, p.strength + cfg("legitimacy.pretenders.strength-growth-per-day", 1.5));
                else p.strength -= cfg("legitimacy.pretenders.strength-decay-per-day", 2.0);
                if (p.strength <= 0) {
                    p.status = "COLLAPSED";
                    // No burned money: the court-in-exile fund pays out
                    // to the claimant's purse on collapse, or queues.
                    if (p.claimantFund > 0) {
                        double fund = p.claimantFund;
                        UUID claimant = parseUuid(p.claimantUuid);
                        if (claimant != null && payPlayerPurse(claimant, fund)) p.claimantFund = 0;
                        else if (claimant != null) {
                            queuePendingPayout("PLAYER", claimant.toString(), fund,
                                    "pretender claimant fund for " + p.claimantName);
                            p.claimantFund = 0;
                        } // no claimant uuid: fund stays named on the record, never burned
                    }
                    core.annals("PRETENDER", "The claim of " + p.claimantName + " against " + f.name() + " fades into tavern talk.");
                }
                continue;
            }
            if (leg >= threshold) continue;
            if (ThreadLocalRandom.current().nextDouble() >= cfg("legitimacy.pretenders.daily-chance", 0.05)) continue;
            // Find a plausible rival: the latest deposed leader in the pool, else a senior officer.
            String claimantUuid = "", claimantName = null, kind = "FORMER_LEADER";
            for (int i = data.claimantPool.size() - 1; i >= 0; i--) {
                String[] parts = data.claimantPool.get(i).split("\\|", 4);
                if (parts.length >= 2 && parts[0].equals(f.id().toString())) {
                    claimantUuid = parts[1];
                    kind = parts.length >= 3 ? parts[2] : "FORMER_LEADER";
                    break;
                }
            }
            if (!claimantUuid.isEmpty()) {
                var off = Bukkit.getOfflinePlayer(UUID.fromString(claimantUuid));
                claimantName = off.getName();
            }
            if (claimantName == null) {
                for (var e : f.memberRanks().entrySet()) {
                    if (e.getValue() == 2 && !e.getKey().equals(f.leader())) {
                        claimantUuid = e.getKey().toString();
                        var off = Bukkit.getOfflinePlayer(e.getKey());
                        claimantName = off.getName();
                        kind = "SENIOR_OFFICER";
                        break;
                    }
                }
            }
            if (claimantName == null) continue; // no plausible rival exists — the rot is quiet, for now
            PretenderRec rec = new PretenderRec("P-" + (++data.pretenderSeq), f.id(), claimantName, claimantUuid, kind, now);
            rec.strength = 10;
            data.pretenders.add(rec);
            core.annals("PRETENDER", claimantName + " emerges as a pretender to the rule of " + f.name()
                    + " (legitimacy " + LegitimacyMath.band(leg) + ").");
            notifyLeader(f.id(), "A pretender emerges: " + claimantName + " presses a claim to your throne. "
                    + "Legitimacy is the cure — victories, sanction, time. (/crown status)");
        }
    }

    // ---- coalitions ----
    private final Set<String> coalitionWarSeen = new HashSet<>();

    private void processCoalitions(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        double threshold = cfg("infamy.coalition-threshold", 40);
        double exit = cfg("infamy.coalition-exit", 20);
        // Formation
        for (var f : all) {
            if (infamyOf(f.id()) < threshold) continue;
            if (data.coalitionAgainst(f.id()) != null) continue;
            CoalitionRec c = new CoalitionRec("K-" + (++data.coalitionSeq), f.id(), now);
            SubjectRec mySubject = data.subjectOf(f.id());
            for (var other : all) {
                if (other.id().equals(f.id())) continue;
                SubjectRec os = data.subjectOf(other.id());
                if (os != null && os.overlord.equals(f.id())) continue;      // its subjects don't get invited
                if (mySubject != null && mySubject.overlord.equals(other.id())) continue; // nor its overlord
                c.invited.add(other.id());
            }
            data.coalitions.add(c);
            core.annals("COALITION", "A coalition forms against " + f.name() + " — the neighbours have had enough.");
            notifyLeader(f.id(), "A COALITION is forming against you. The world is organising. (/crown coalition)");
            for (UUID inv : c.invited) notifyLeader(inv, "A coalition is forming against " + f.name()
                    + ". Join the stance if you share the grievance: /crown coalition");
        }
        // Exit
        for (CoalitionRec c : new ArrayList<>(data.coalitions)) {
            if ("RESOLVED".equals(c.status)) continue;
            boolean warNow = false;
            for (UUID m : c.members) if (factions.atWarBetween(m, c.target)) { warNow = true; coalitionWarSeen.add(c.id); break; }
            boolean warResolved = coalitionWarSeen.contains(c.id) && !warNow;
            if (CoalitionMath.shouldExit(infamyOf(c.target), exit, warResolved)) {
                c.status = "RESOLVED";
                coalitionWarSeen.remove(c.id);
                for (UUID m : c.members) addPrestige(m, cfg("rewards.coalition-resolution-prestige", 5), "coalition work done");
                core.annals("COALITION", "The coalition against " + nameOf(c.target) + " dissolves — its work is done or its grievance spent.");
                notifyLeader(c.target, "The coalition against you has dissolved.");
            }
        }
    }

    // ---- claims & fabrication ----
    private void processClaims(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        // Presence renewal + expiry
        int renewDist = cfgI("claims.presence-renew-chunks", 3);
        data.claims.removeIf(c -> {
            var holder = byId.get(c.holder);
            if (holder == null) return true;
            for (String owned : holder.claims())
                if (ClaimMath.presenceRenews(ClaimMath.chunkDistance(c.claimKey, owned), renewDist)) { c.lastRenewedDay = now; break; }
            return ClaimMath.expired(c.lastRenewedDay, now, cfgI("claims.expiry-days", 365));
        });
        // Historical claims: land you lost within memory is land you claim.
        long memory = cfgI("claims.historical-memory-days", 365);
        for (String line : new ArrayList<>(data.lostClaims)) {
            String[] p = line.split("\\|", 3);
            if (p.length < 3) continue;
            UUID loser = parseUuid(p[0]);
            long lostDay = parseL(p[2]);
            if (loser == null || now - lostDay > memory) continue;
            String ownerNow = data.lastOwner.get(p[1]);
            if (ownerNow == null || ownerNow.equals(p[0])) continue;
            UUID target = parseUuid(ownerNow);
            if (target == null) continue;
            boolean exists = data.claims.stream().anyMatch(c -> c.holder.equals(loser) && c.claimKey.equals(p[1]));
            if (!exists) data.claims.add(new ClaimRec("C-" + (++data.claimSeq), loser, target, p[1], "HISTORICAL", now));
        }
        // Holy-site claims: your faith's holy ground in foreign hands is your claim.
        if (faith.available()) {
            for (var site : faith.holySites()) {
                for (var f : all) {
                    if (f.id().equals(site.holderFaction())) continue;
                    String sf = faith.stateFaithOf(f.id());
                    if (!site.religionId().equals(sf) && !site.religionId().equals(faith.majorityFaithOf(f.id()))) continue;
                    boolean exists = data.claims.stream().anyMatch(c -> c.holder.equals(f.id()) && c.claimKey.equals(site.claimKey()));
                    if (!exists) data.claims.add(new ClaimRec("C-" + (++data.claimSeq), f.id(), site.holderFaction(), site.claimKey(), "HOLY", now));
                }
            }
        }
        // Fabrication projects complete
        for (FabricationRec fab : new ArrayList<>(data.fabrications)) {
            if (now < fab.completesDay) continue;
            data.fabrications.remove(fab);
            boolean exists = data.claims.stream().anyMatch(c -> c.holder.equals(fab.faction) && c.claimKey.equals(fab.claimKey));
            if (!exists) {
                data.claims.add(new ClaimRec("C-" + (++data.claimSeq), fab.faction, fab.targetFaction, fab.claimKey, "FABRICATED", now));
                notifyLeader(fab.faction, "Your agents have manufactured a claim on " + nameOf(fab.targetFaction) + "'s land. It will hold — probably.");
                if (ThreadLocalRandom.current().nextDouble() < cfg("claims.fabrication.attribution-chance", 0.35)) {
                    data.infamy.merge(fab.faction.toString(), cfg("claims.fabrication.attribution-infamy", 10), Double::sum);
                    notifyLeader(fab.targetFaction, "Your spies trace a fabricated claim on your land back to " + nameOf(fab.faction) + ".");
                }
            }
        }
    }

    // ---- missions (§C6: reward-only, faction-level conditions, auto-granted) ----
    public void evaluateMissions(FactionsHook.FactionInfo f, long now) {
        if (!plugin.getConfig().getBoolean("missions.enabled", true)) return;
        String treeId = data.missionTreeOf(f.id());
        if (treeId.isEmpty()) { treeId = "statehood"; data.setMissionState(f.id(), treeId, List.of()); }
        MissionTrees.Tree tree = missionTree(treeId);
        if (tree == null) return;
        List<String> done = new ArrayList<>(data.missionDoneOf(f.id()));
        Map<String, Double> stats = missionStats(f);
        boolean changed = false;
        for (MissionTrees.Node node : tree.nodes()) {
            if (done.contains(node.id())) continue;
            double value = stats.getOrDefault(node.condition(), 0.0);
            if (value < node.target()) break; // sequential: the tree is a path, not a buffet
            done.add(node.id());
            changed = true;
            grantMissionReward(f, node, now);
        }
        if (changed) data.setMissionState(f.id(), treeId, done);
        // Tree complete: statehood graduates into the government tree.
        if (done.size() >= tree.nodes().size() && "statehood".equals(treeId)) {
            String govTree = f.governmentId() == null ? "statehood" : f.governmentId().toLowerCase();
            if (missionTree(govTree) != null && !govTree.equals(treeId)) {
                data.setMissionState(f.id(), govTree, List.of());
                notifyLeader(f.id(), "Statehood achieved. Your " + govTree + " mission tree is open. (/crown missions)");
            }
        }
        if (changed) save();
    }

    private MissionTrees.Tree missionTree(String id) {
        for (var t : MissionTrees.allTrees()) if (t.id().equalsIgnoreCase(id)) return t;
        return null;
    }

    private Map<String, Double> missionStats(FactionsHook.FactionInfo f) {
        Map<String, Double> s = new HashMap<>();
        s.put("CLAIMS", (double) f.claimCount());
        s.put("TREASURY", f.treasuryBalance());
        s.put("CITIZENS", (double) npcs.citizensOf(f.id()));
        s.put("MEMBERS", (double) f.memberCount());
        s.put("TEMPLES", (double) faith.templesOfFaction(f.id()));
        s.put("SUBJECTS", (double) data.subjectsOf(f.id()).size());
        long cores = data.cores.stream().filter(l -> l.startsWith(f.id() + "|")).count();
        s.put("CORES", (double) cores);
        s.put("LEGITIMACY", legitimacy(f.id()));
        s.put("PRESTIGE", prestigeOf(f.id()));
        s.put("AGE_DAYS", (double) Math.max(0, today() - DayMath.epochDayOfMillis(f.createdAt())));
        return s;
    }

    private void grantMissionReward(FactionsHook.FactionInfo f, MissionTrees.Node node, long now) {
        switch (node.rewardKind()) {
            case "TREASURY" -> {
                // 1.2.9 (code-quality pass, named fix): the reward
                // deposit is CHECKED. The caller records the node
                // complete either way, so a failed deposit would
                // strand the reward silently — log it at SEVERE and
                // let the leader's notice name the failure instead of
                // implying the reward landed.
                if (node.rewardAmount() > 0 && !factions.treasuryDeposit(f.id(), node.rewardAmount())) {
                    plugin.getLogger().severe("Mission reward for " + f.name() + " (node " + node.id() + "): the treasury deposit of "
                            + node.rewardAmount() + " failed — the mission stands complete but the reward did not land; staff must pay it by hand.");
                    notifyLeader(f.id(), "Mission complete: " + node.name() + " — the treasury reward of " + (int) node.rewardAmount()
                            + " could not be paid (logged for staff).");
                    return;
                }
            }
            case "PRESTIGE" -> addPrestige(f.id(), node.rewardAmount(), "mission " + node.id());
            case "LEGITIMACY" -> data.addLegitimacyEvent(f.id(), now, node.rewardAmount(), "MISSION", "mission: " + node.name());
            case "CHIP" -> data.claimChips.merge(f.id().toString(), (int) node.rewardAmount(), Integer::sum);
            case "MONUMENT" -> {
                data.monuments.add(f.id() + "|" + now + "|" + node.name());
                core.annals("MONUMENT", f.name() + " raises a monument: " + node.name() + ".");
            }
            default -> { /* unknown reward kinds are ignored, never fatal */ }
        }
        notifyLeader(f.id(), "Mission complete: " + node.name() + " — " + node.rewardText());
    }

    // ---- unions (§C11) ----
    private void processUnions(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        // FORMATION (§C11 trigger): one person FIRST in two factions'
        // active lines at once. The trigger math is NPCs' UnionMath,
        // cited through NpcsHook; the lines are NPCs §28.13 data. No
        // player act exists here — marriage is the road, the daily
        // cycle is the witness (§C0 no-maintenance law).
        if (plugin.getConfig().getBoolean("unions.formation-enabled", true) && npcs.available())
            evaluateUnionFormation(all, byId, now);

        for (UnionRec u : new ArrayList<>(data.unions)) {
            if (!"ACTIVE".equals(u.status)) continue;
            if (!byId.containsKey(u.senior) || !byId.containsKey(u.junior)) { u.status = "DISSOLVED"; continue; }

            // Per-generation survival: a succession on the NPCs side
            // (a new first-in-line in either partner) ends the union by
            // inheritance law even when no Factions leadership changed.
            if (!u.sovereignId.isEmpty() && npcs.available()) {
                String firstSenior = npcs.firstInLine(u.senior);
                String firstJunior = npcs.firstInLine(u.junior);
                boolean lostSenior = firstSenior != null && !npcs.unionSurvivesSuccession(u.sovereignId, firstSenior);
                boolean lostJunior = firstJunior != null && !npcs.unionSurvivesSuccession(u.sovereignId, firstJunior);
                if (lostSenior || lostJunior) { endUnion(u, "INHERITANCE", now); continue; }
            }

            // Constitution strain: decree-class amendments imposed on
            // the JUNIOR's charter since the watermark are the
            // sovereign ruling the junior by fiat (§C11 union law).
            var amendments = factions.constitutionAmendments(u.junior);
            if (u.juniorAmendmentsSeen > amendments.size()) u.juniorAmendmentsSeen = amendments.size(); // charter replaced wholesale: re-baseline
            for (int i = u.juniorAmendmentsSeen; i < amendments.size(); i++) {
                if (UnionMath.isDecreeVia(amendments.get(i).via()))
                    u.strain = UnionMath.strainAfter(u.strain, true, false, false,
                            cfg("unions.strain-constitution-violation", 25), 0);
            }
            u.juniorAmendmentsSeen = amendments.size();

            // Time heals, slowly; sustained time above the line is counted for dissolution.
            u.strain = Math.max(0, u.strain - cfg("unions.strain-decay-per-day", 1));
            if (u.strain >= cfg("unions.strain-dissolution", 60)) u.strainDaysAbove++;
            else u.strainDaysAbove = 0;
        }
    }

    /** The §C11 formation evaluation: scan every pair of factions for one person heading both active lines. */
    private void evaluateUnionFormation(List<FactionsHook.FactionInfo> all, Map<UUID, FactionsHook.FactionInfo> byId, long now) {
        Map<UUID, String> firsts = new HashMap<>();
        for (var f : all) {
            String first = npcs.firstInLine(f.id());
            if (first != null && !first.isEmpty()) firsts.put(f.id(), first);
        }
        List<UUID> ids = new ArrayList<>(firsts.keySet());
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                UUID a = ids.get(i), b = ids.get(j);
                if (!npcs.unionTrigger(firsts.get(a), firsts.get(b))) continue;
                // One bond per crown: neither partner may already stand in a union or under an overlord.
                if (data.unionInvolving(a) != null || data.unionInvolving(b) != null) continue;
                if (data.subjectOf(a) != null || data.subjectOf(b) != null) continue;
                formUnion(byId.get(a), byId.get(b), firsts.get(a), now);
            }
        }
    }

    /** Seal a personal union between two factions under one sovereign (person id from NPCs succession data). */
    public void formUnion(FactionsHook.FactionInfo a, FactionsHook.FactionInfo b, String sovereignId, long now) {
        if (a == null || b == null || sovereignId == null) return;
        String juniorId = npcs.juniorPartner(a.id(), a.claimCount(), b.id(), b.claimCount());
        UUID junior = UUID.fromString(juniorId);
        UUID senior = junior.equals(a.id()) ? b.id() : a.id();
        String sovereignName = npcs.personName(sovereignId);
        if (sovereignName.isEmpty()) sovereignName = sovereignId;
        UnionRec u = new UnionRec(senior, junior, sovereignName, now);
        u.sovereignId = sovereignId;
        u.juniorAmendmentsSeen = factions.constitutionAmendments(junior).size();
        data.unions.add(u);
        // The §C1 subject link, special-cased: type UNION is exempt from
        // tribute, liberty and protection duty by UnionMath's invariant.
        data.subjects.add(new SubjectRec(junior, senior, "UNION", "UNION", now, 0));
        core.annals("UNION", "A personal union: " + sovereignName + " stands first in the lines of both "
                + nameOf(senior) + " and " + nameOf(junior) + " — two kingdoms, one crown. "
                + nameOf(junior) + " keeps its own government, constitution and people.");
        notifyLeader(senior, "A PERSONAL UNION is yours: " + sovereignName + " wears both crowns. "
                + nameOf(junior) + " is your junior partner — no tribute, mutual defence, its charter its own.");
        notifyLeader(junior, "A PERSONAL UNION: " + sovereignName + " wears both crowns. You keep your government, "
                + "constitution and people; the senior crown defends you, and separate wars need its assent. (/crown unions)");
        plugin.getLogger().info("Personal union formed: " + senior + " (senior) + " + junior + " (junior) under " + sovereignName + ".");
    }

    /** End an active union: INHERITANCE (a different heir — peaceful or
     *  contested by strain) or STRAIN (sustained strain, dissolved at a
     *  succession re-test — always contested). The UNION subject link
     *  ends with it; nothing else about either faction changes. */
    private void endUnion(UnionRec u, String how, long now) {
        u.status = "DISSOLVED";
        SubjectRec link = data.subjectOf(u.junior);
        if (link != null && "UNION".equals(link.type)) link.status = "ENDED";
        boolean contested = "STRAIN".equals(how) || UnionMath.contested(u.strain, cfg("unions.strain-contested", 40));
        String text = "INHERITANCE".equals(how)
                ? "The personal union of " + nameOf(u.senior) + " and " + nameOf(u.junior) + " ends by inheritance — "
                    + (contested ? "a contested parting, the crowns divided under old grievances."
                                 : "the crowns part in peace, as the law of succession provides.")
                : "The personal union of " + nameOf(u.senior) + " and " + nameOf(u.junior)
                    + " dissolves under sustained strain — the junior crown will no longer be ruled by fiat.";
        core.annals("UNION", text);
        notifyLeader(u.senior, "Your personal union with " + nameOf(u.junior) + " has ended.");
        notifyLeader(u.junior, "Your personal union with " + nameOf(u.senior) + " has ended.");
    }

    /** Re-test a union after a succession in one partner (§C11: unions
     *  are PER-GENERATION). If NPCs line data shows the sovereign no
     *  longer heads BOTH lines, the union ends by inheritance; if it
     *  survives, the re-test itself strains it, and strain sustained
     *  above the threshold dissolves it here — at the succession, as
     *  the law requires. */
    public void unionRetest(UUID factionId, long now) {
        UnionRec u = data.unionInvolving(factionId);
        if (u == null) return;
        u.lastRetestDay = now;
        if (!u.sovereignId.isEmpty() && npcs.available()) {
            String firstSenior = npcs.firstInLine(u.senior);
            String firstJunior = npcs.firstInLine(u.junior);
            boolean lostSenior = firstSenior != null && !npcs.unionSurvivesSuccession(u.sovereignId, firstSenior);
            boolean lostJunior = firstJunior != null && !npcs.unionSurvivesSuccession(u.sovereignId, firstJunior);
            if (lostSenior || lostJunior) { endUnion(u, "INHERITANCE", now); return; }
        }
        u.strain = UnionMath.strainAfter(u.strain, false, true, false,
                cfg("unions.strain-constitution-violation", 25), cfg("unions.strain-succession-retest", 10));
        if (u.strain >= cfg("unions.strain-dissolution", 60)) u.strainDaysAbove = Math.max(u.strainDaysAbove, 1);
        if (UnionMath.dissolutionDue(u.strain, u.strainDaysAbove,
                cfg("unions.strain-dissolution", 60), cfgI("unions.strain-sustained-days", 3)))
            endUnion(u, "STRAIN", now);
    }

    // ---- §C11 public union API (the standing relations other systems read) ----

    /** True when a and b are the two partners of one ACTIVE personal union (either order). */
    public boolean isUnionPartner(UUID a, UUID b) {
        if (a == null || b == null) return false;
        UnionRec u = data.unionInvolving(a);
        return u != null && (u.senior.equals(b) || u.junior.equals(b));
    }

    /** §C11 union law: mutual defence between partners is AUTOMATIC — a standing relation, not a treaty to sign. */
    public boolean hasMutualDefense(UUID a, UUID b) { return isUnionPartner(a, b); }

    /** The junior's live war assent expiry day, or -1 when no assent stands. */
    public long warAssentExpiry(UUID juniorId) { return data.warAssentExpiry(juniorId, today()); }

    /**
     * §C11 union law: a junior partner's SEPARATE war requires the
     * sovereign's assent. Crown records the rule and the assent here;
     * Factions owns war declaration and exposes no veto seam, so
     * enforcement inside Factions' declare path is a named remainder
     * (see SPEC §C11 record) — this predicate is the gate any consumer
     * with a seam reads. The senior partner always acts freely.
     */
    public boolean canDeclareWarIndependently(UUID factionId) {
        UnionRec u = data.unionInvolving(factionId);
        if (u == null || !u.junior.equals(factionId)) return true;
        return data.hasLiveWarAssent(factionId, today());
    }

    /** The senior partner's leader grants the junior assent to wage a separate war (config days). */
    public String grantWarAssent(UUID senior, UUID junior) {
        UnionRec u = data.unionInvolving(senior);
        if (u == null || !u.senior.equals(senior) || !u.junior.equals(junior))
            return nameOf(junior) + " is not your junior union partner.";
        long now = today();
        long expires = now + cfgI("unions.war-assent-days", 7);
        data.grantWarAssent(junior, now, expires);
        core.annals("UNION", nameOf(senior) + " grants " + nameOf(junior)
                + " the sovereign's assent to wage its own war (until day " + expires + ").");
        notifyLeader(junior, nameOf(senior) + " grants your crown the sovereign's assent: a separate war of yours "
                + "carries the union's blessing until day " + expires + ".");
        save();
        return "Assent granted to " + nameOf(junior) + " until day " + expires + ".";
    }

    /** Leader-gated twin of {@link #grantWarAssent} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String grantWarAssent(UUID actorPlayer, UUID senior, UUID junior) {
        if (!isLeader(factions.byId(senior), actorPlayer)) return LeaderGate.REFUSAL;
        return grantWarAssent(senior, junior);
    }

    /** §C3 fog read: NPCs espionage narrowing when it reports, else the config default — exactly the 1.0.0 behaviour. */
    public double enemyFogWidth(UUID viewerFaction, UUID targetFaction) {
        return ExhaustionMath.effectiveFogWidth(npcs.espionageFogWidth(viewerFaction, targetFaction),
                cfg("exhaustion.enemy-fog", 15));
    }

    public boolean unitedKingdomUnlocked(UnionRec u) {
        return UnionMath.integrationUnlocked(today() - u.sinceDay, cfgI("unions.generation-days", 30),
                legitimacy(u.senior), legitimacy(u.junior), cfg("unions.legitimacy-floor", 60));
    }

    // ==================================================================
    // PLAYER ACTIONS (GUI + command parity: both surfaces call these)
    // Every method returns a human result string for the caller.
    // ==================================================================

    /** How many legitimacy causes BOTH status surfaces show (1.2.2 parity: was GUI 12 vs text 5). */
    public static final int STATUS_CAUSES = 12;

    public boolean isLeader(FactionsHook.FactionInfo f, UUID player) {
        return f != null && LeaderGate.isLeader(f.leader(), player);
    }

    public String propose(UUID actorFaction, UUID targetFaction, String kind, String subjectType, String sovereignName, boolean byAdmin) {
        // 1.2.4 parity (PD-1): the GUI type picker and tab completion
        // offer only the three lawful bonds, but the text leg passed
        // any token through and it was stored verbatim. The manager —
        // the one path both legs share — now refuses an unknown type.
        if (("SUBJUGATION".equals(kind) || "PROTECTION".equals(kind))
                && !com.argutus.crown.logic.SubjectTypes.isValid(subjectType))
            return "Unknown subject type '" + subjectType + "' — the lawful bonds are VASSAL, TRIBUTARY and PUPPET.";
        if (actorFaction.equals(targetFaction)) return "A faction cannot propose to itself.";
        var target = factions.byId(targetFaction);
        if (target == null) return "No such faction.";
        if (data.subjectOf(actorFaction) != null && "SUBJUGATION".equals(kind))
            return "A subject cannot take subjects of its own.";
        if (data.subjectOf(targetFaction) != null && "SUBJUGATION".equals(kind))
            return nameOf(targetFaction) + " already answers to an overlord.";
        for (ProposalRec p : data.proposals)
            if ("PENDING".equals(p.status) && p.fromFaction.equals(actorFaction) && p.toFaction.equals(targetFaction) && p.kind.equals(kind))
                return "That proposal is already on their table.";
        ProposalRec p = new ProposalRec("D-" + (++data.proposalSeq), actorFaction, targetFaction, kind,
                subjectType, sovereignName, today(), today() + 7);
        data.proposals.add(p);
        save();
        String what = switch (kind) {
            case "PROTECTION" -> "You seek the protection of " + target.name() + " — if they accept, you become their "
                    + subjectType.toLowerCase() + ".";
            case "UNION" -> nameOf(actorFaction) + " proposes a PERSONAL UNION under " + sovereignName + ".";
            default -> nameOf(actorFaction) + " proposes that " + target.name() + " kneel as its " + subjectType.toLowerCase() + ".";
        };
        notifyLeader(targetFaction, what + " (/crown diplomacy)");
        return "Proposal sent to " + target.name() + ". It stands for 7 days.";
    }

    /**
     * Leader-gated twin of {@link #propose} (1.2.5 parity fix, full-audit
     * V8): the GUI propose flow (type picker + the union sovereign chat
     * capture) calls this so a stale panel can no longer commit the
     * faction after the clicker lost leadership — the text leg has
     * always gated via requireLeader before reaching the ungated method.
     */
    public String propose(UUID actorPlayer, UUID actorFaction, UUID targetFaction, String kind, String subjectType, String sovereignName) {
        if (!isLeader(factions.byId(actorFaction), actorPlayer)) return LeaderGate.REFUSAL;
        return propose(actorFaction, targetFaction, kind, subjectType, sovereignName, false);
    }

    public String respondProposal(UUID responderFaction, String proposalId, boolean accept) {
        ProposalRec p = null;
        for (ProposalRec x : data.proposals) if (x.id.equalsIgnoreCase(proposalId)) { p = x; break; }
        if (p == null || !"PENDING".equals(p.status)) return "No such pending proposal.";
        if (!p.toFaction.equals(responderFaction)) return "That proposal is not addressed to your faction.";
        if (today() > p.expiresDay) { p.status = "EXPIRED"; save(); return "The proposal has expired."; }
        p.status = accept ? "ACCEPTED" : "DECLINED";
        if (!accept) {
            save();
            notifyLeader(p.fromFaction, nameOf(responderFaction) + " declines your proposal.");
            return "Declined. Their envoy rides home.";
        }
        long now = today();
        switch (p.kind) {
            case "SUBJUGATION", "PROTECTION" -> {
                UUID subject = "SUBJUGATION".equals(p.kind) ? p.toFaction : p.fromFaction;
                UUID overlord = "SUBJUGATION".equals(p.kind) ? p.fromFaction : p.toFaction;
                var sInfo = factions.byId(subject);
                double tribute = tributeFor(p.subjectType, sInfo == null ? 0 : sInfo.claimCount());
                data.subjects.add(new SubjectRec(subject, overlord, p.subjectType,
                        "PROTECTION".equals(p.kind) ? "DIPLOMACY" : "DIPLOMACY", now, tribute));
                core.annals("SUBJECT", nameOf(subject) + " kneels to " + nameOf(overlord) + " as its " + p.subjectType.toLowerCase() + ".");
                notifyLeader(p.fromFaction, nameOf(responderFaction) + " accepts. The bond is sealed.");
                save();
                return "Accepted. " + nameOf(subject) + " is now a " + p.subjectType.toLowerCase() + " of " + nameOf(overlord) + ".";
            }
            case "UNION" -> {
                var a = factions.byId(p.fromFaction);
                var b = factions.byId(p.toFaction);
                if (a == null || b == null) { save(); return "One of the factions is gone."; }
                UUID senior = a.claimCount() >= b.claimCount() ? a.id() : b.id();
                UUID junior = senior.equals(a.id()) ? b.id() : a.id();
                data.unions.add(new UnionRec(senior, junior, p.sovereignName, now));
                data.subjects.add(new SubjectRec(junior, senior, "UNION", "UNION", now, 0));
                core.annals("UNION", "A personal union: " + p.sovereignName + " wears the crowns of both "
                        + nameOf(senior) + " and " + nameOf(junior) + ". Two kingdoms, one crown.");
                notifyLeader(p.fromFaction, "The union is sealed under " + p.sovereignName + ".");
                save();
                return "The personal union is sealed. " + nameOf(junior) + " keeps its own government, constitution and people.";
            }
            default -> { save(); return "Unknown proposal kind."; }
        }
    }

    /**
     * Leader-gated twin of {@link #respondProposal} (1.2.2 parity fix):
     * the GUI click handler calls this so a non-leader member gets the
     * text leg's refusal instead of sealing a bond. The ungated method
     * stays for the command (which gates via requireLeader) and admin.
     */
    public String respondProposal(UUID actorPlayer, UUID responderFaction, String proposalId, boolean accept) {
        if (!isLeader(factions.byId(responderFaction), actorPlayer)) return LeaderGate.REFUSAL;
        return respondProposal(responderFaction, proposalId, accept);
    }

    public String releaseSubject(UUID overlord, UUID subject) {
        SubjectRec rec = data.subjectOf(subject);
        if (rec == null || !rec.overlord.equals(overlord)) return nameOf(subject) + " is not your subject.";
        rec.status = "ENDED";
        addPrestige(overlord, cfg("rewards.release-prestige", 5), "released a subject");
        core.annals("RELEASE", nameOf(overlord) + " releases " + nameOf(subject) + " from its bond, freely and with honour.");
        notifyLeader(subject, nameOf(overlord) + " has released you from your bond. You are free.");
        save();
        return nameOf(subject) + " released. The world notices generosity.";
    }

    /** Leader-gated twin of {@link #releaseSubject} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String releaseSubject(UUID actorPlayer, UUID overlord, UUID subject) {
        if (!isLeader(factions.byId(overlord), actorPlayer)) return LeaderGate.REFUSAL;
        return releaseSubject(overlord, subject);
    }

    public String startIntegration(UUID overlord, UUID subject) {
        SubjectRec rec = data.subjectOf(subject);
        if (rec == null || !rec.overlord.equals(overlord)) return nameOf(subject) + " is not your subject.";
        if ("UNION".equals(rec.type)) return "A union partner is integrated through the United Kingdom, not absorption.";
        if (rec.libertyDesire >= cfg("subjects.liberty.demand-threshold", 60))
            return nameOf(subject) + " is restless — integration would be read as annexation. Its liberty desire is "
                    + (int) rec.libertyDesire + ".";
        if (rec.integrationStartDay >= 0) return "Integration is already under way.";
        rec.integrationStartDay = today();
        notifyLeader(subject, "Your overlord begins the long work of integration. In "
                + cfgI("subjects.integration-days", 30) + " days your peoples become one — unless your people object.");
        save();
        return "Integration begun. It completes in " + cfgI("subjects.integration-days", 30)
                + " days if " + nameOf(subject) + " stays willing.";
    }

    /** Leader-gated twin of {@link #startIntegration} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String startIntegration(UUID actorPlayer, UUID overlord, UUID subject) {
        if (!isLeader(factions.byId(overlord), actorPlayer)) return LeaderGate.REFUSAL;
        return startIntegration(overlord, subject);
    }

    /** The re-assertion treasury cost, quoted at the point of action (1.2.8, shipped-code audit NEW-4) — reassert() charges through this same read, so the quote IS the charge (the fabricationCost pattern). */
    public double reassertCost() { return cfg("subjects.liberty.reassert-cost", 200); }

    public String reassert(UUID overlord, UUID subject) {
        SubjectRec rec = data.subjectOf(subject);
        if (rec == null || !rec.overlord.equals(overlord)) return nameOf(subject) + " is not your subject.";
        if (!"REBELLING".equals(rec.status)) return nameOf(subject) + " is not rebelling.";
        double cost = reassertCost();
        // No burned money (Tyler 2026-12-11): the re-assertion cost is
        // credited to the SUBJECT realm's treasury (the realm whose
        // rising is put down is rebuilt with it) — debit == credit, a
        // failed credit refunds the overlord and the act aborts.
        if (!routeTreasuryCharge(overlord, subject, cost, "re-assertion over " + nameOf(subject)))
            return "Your treasury cannot fund a re-assertion (" + (int) cost + " needed, paid to "
                    + nameOf(subject) + "'s treasury).";
        rec.status = "ACTIVE";
        rec.rebellionStartDay = -1;
        rec.libertyDesire *= 0.5;
        core.annals("REBELLION", nameOf(overlord) + " re-asserts its rule over " + nameOf(subject) + ". The rising is put down — for now.");
        notifyLeader(subject, nameOf(overlord) + " re-asserts its rule. The rising is over — for now.");
        save();
        return "Rule re-asserted over " + nameOf(subject) + " (" + (int) cost + " credited to its treasury). Its liberty desire cools, but it remembers.";
    }

    /** Leader-gated twin of {@link #reassert} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String reassert(UUID actorPlayer, UUID overlord, UUID subject) {
        if (!isLeader(factions.byId(overlord), actorPlayer)) return LeaderGate.REFUSAL;
        return reassert(overlord, subject);
    }

    public String fabricate(UUID actor, UUID targetFaction, String claimKey) {
        var target = factions.byId(targetFaction);
        if (target == null) return "No such faction.";
        if (!target.claims().contains(claimKey)) return "That claim does not belong to " + target.name() + ".";
        if (data.claims.stream().anyMatch(c -> c.holder.equals(actor) && c.claimKey.equals(claimKey)))
            return "You already hold a claim there.";
        if (data.fabrications.stream().anyMatch(f -> f.faction.equals(actor) && f.claimKey.equals(claimKey)))
            return "A fabrication is already under way for that claim.";
        double cost = fabricationCost();
        // No burned money (Tyler 2026-12-11): the fabrication fee is
        // credited to the TARGET realm's treasury (its deeds registry
        // is where the forged claim is lodged) — debit == credit, a
        // failed credit refunds the actor and the act aborts.
        if (!routeTreasuryCharge(actor, targetFaction, cost, "fabricated claim on " + target.name()))
            return "Fabrication costs " + (int) cost + " from the faction treasury (paid to "
                    + target.name() + "'s treasury).";
        data.fabrications.add(new FabricationRec(actor, targetFaction, claimKey, today(),
                today() + cfgI("claims.fabrication.days", 14)));
        save();
        return "Your clerks begin forging the deeds (" + (int) cost + " credited to " + target.name() + "'s treasury). A claim on " + target.name() + " in "
                + cfgI("claims.fabrication.days", 14) + " days — if the ink holds.";
    }

    /** Leader-gated twin of {@link #fabricate} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String fabricate(UUID actorPlayer, UUID actor, UUID targetFaction, String claimKey) {
        if (!isLeader(factions.byId(actor), actorPlayer)) return LeaderGate.REFUSAL;
        return fabricate(actor, targetFaction, claimKey);
    }

    public String renounceClaim(UUID actor, String claimId) {
        ClaimRec found = null;
        for (ClaimRec c : data.claims) if (c.id.equalsIgnoreCase(claimId) && c.holder.equals(actor)) { found = c; break; }
        if (found == null) return "No such claim of yours.";
        data.claims.remove(found);
        addPrestige(actor, cfg("claims.renounce-prestige", 2), "renounced a claim");
        save();
        return "Claim renounced. A chip cashed in goodwill — the neighbours remember who gave up a grievance.";
    }

    /** Leader-gated twin of {@link #renounceClaim} (1.2.2 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String renounceClaim(UUID actorPlayer, UUID actorFaction, String claimId) {
        if (!isLeader(factions.byId(actorFaction), actorPlayer)) return LeaderGate.REFUSAL;
        return renounceClaim(actorFaction, claimId);
    }

    public String spendChip(UUID actor, UUID targetFaction) {
        int chips = data.claimChips.getOrDefault(actor.toString(), 0);
        if (chips <= 0) return "You hold no claim chips. Mission trees grant them.";
        // 1.2.5 parity (full-audit V7): the GUI target picker excludes
        // the caller's own faction, but the text leg could spend a
        // chip on it — pressing a claim on the caller's own heartland
        // and consuming the chip. The manager now refuses self-targets,
        // the same categorical refusal propose() has always carried.
        if (actor.equals(targetFaction)) return "A faction cannot spend a claim chip on itself.";
        var target = factions.byId(targetFaction);
        if (target == null) return "No such faction.";
        String key = target.homeClaimKey();
        if (key == null) key = target.claims().stream().findFirst().orElse(null);
        if (key == null) return target.name() + " holds no land to claim.";
        final String claimKey = key;
        if (data.claims.stream().anyMatch(c -> c.holder.equals(actor) && c.claimKey.equals(claimKey)))
            return "You already hold a claim on their heartland.";
        data.claimChips.put(actor.toString(), chips - 1);
        data.claims.add(new ClaimRec("C-" + (++data.claimSeq), actor, targetFaction, claimKey, "CHIP", today()));
        save();
        return "Chip spent: you now press a claim on the heartland of " + target.name() + ".";
    }

    /** Leader-gated twin of {@link #spendChip} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String spendChip(UUID actorPlayer, UUID actor, UUID targetFaction) {
        if (!isLeader(factions.byId(actor), actorPlayer)) return LeaderGate.REFUSAL;
        return spendChip(actor, targetFaction);
    }

    /** The pretender funding step, quoted at the point of action (1.2.6 GUI-flow fix, audit S2) — fundPretender's own config read. */
    public double pretenderFundStep() { return cfg("legitimacy.pretenders.fund-step", 100); }

    /** The fabrication fee, quoted at the point of action (1.2.7 tail fix, re-audit NEW-1) — fabricate() charges through this same read, so the quote IS the charge. */
    public double fabricationCost() { return cfg("claims.fabrication.cost", 250); }

    public String fundPretender(UUID funder, String pretenderId) {
        PretenderRec p = null;
        for (PretenderRec x : data.pretenders) if (x.id.equalsIgnoreCase(pretenderId)) { p = x; break; }
        if (p == null || !"ACTIVE".equals(p.status)) return "No such active pretender.";
        if (p.faction.equals(funder)) return "You do not fund claims against yourself.";
        double step = cfg("legitimacy.pretenders.fund-step", 100);
        if (!factions.treasuryWithdraw(funder, step)) return "Funding costs " + (int) step + " from your treasury per step.";
        // No burned money (Tyler 2026-12-11): the step actually lands
        // in the claimant's purse; when it cannot (no claimant uuid /
        // no economy), it credits the claimant's court-in-exile FUND
        // on the record — debit == credit either way, announced.
        UUID claimant = parseUuid(p.claimantUuid);
        boolean toPurse = claimant != null && payPlayerPurse(claimant, step);
        if (!toPurse) p.claimantFund += step;
        p.fundingTotal += step;
        p.strength = Math.min(100, p.strength + cfg("legitimacy.pretenders.fund-strength", 5));
        save();
        return "Coin reaches " + p.claimantName + (toPurse
                ? "'s purse (" + (int) step + ")."
                : "'s court-in-exile fund (" + (int) step + "; fund now " + (int) p.claimantFund + ").")
                + " Their claim against " + nameOf(p.faction) + " strengthens.";
    }

    /** Leader-gated twin of {@link #fundPretender} (1.2.2 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String fundPretender(UUID actorPlayer, UUID funderFaction, String pretenderId) {
        if (!isLeader(factions.byId(funderFaction), actorPlayer)) return LeaderGate.REFUSAL;
        return fundPretender(funderFaction, pretenderId);
    }

    public String joinCoalition(UUID actor, String coalitionId) {
        CoalitionRec c = null;
        for (CoalitionRec x : data.coalitions) if (x.id.equalsIgnoreCase(coalitionId)) { c = x; break; }
        if (c == null || "RESOLVED".equals(c.status)) return "No such open coalition.";
        if (!c.invited.contains(actor)) return "Your faction was not invited to that coalition.";
        c.invited.remove(actor);
        c.members.add(actor);
        c.status = "ACTIVE";
        core.annals("COALITION", nameOf(actor) + " joins the coalition against " + nameOf(c.target) + ".");
        save();
        return "Your banner joins the coalition against " + nameOf(c.target) + ".";
    }

    /** Leader-gated twin of {@link #joinCoalition} (1.2.2 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String joinCoalition(UUID actorPlayer, UUID actorFaction, String coalitionId) {
        if (!isLeader(factions.byId(actorFaction), actorPlayer)) return LeaderGate.REFUSAL;
        return joinCoalition(actorFaction, coalitionId);
    }

    public String proposeUnitedKingdom(UUID senior) {
        UnionRec u = data.unionInvolving(senior);
        if (u == null || !u.senior.equals(senior)) return "Only the senior partner of a personal union can propose the United Kingdom.";
        if (!unitedKingdomUnlocked(u))
            return "Not yet: a union must hold a full generation (" + cfgI("unions.generation-days", 30)
                    + " days) with legitimacy at " + (int) cfg("unions.legitimacy-floor", 60) + "+ in BOTH partners. "
                    + "Senior " + (int) legitimacy(u.senior) + ", junior " + (int) legitimacy(u.junior)
                    + ", union age " + (today() - u.sinceDay) + " days.";
        unitePending.put(senior, today());
        notifyLeader(u.junior, nameOf(senior) + " proposes the UNITED KINGDOM — one realm, one constitution, forever. "
                + "Your charter is archived with honour; your people keep homes, faiths and work. (/crown unite confirm)");
        return "The United Kingdom is proposed to " + nameOf(u.junior) + ". Their leader must confirm.";
    }

    /** Leader-gated twin of {@link #proposeUnitedKingdom} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String proposeUnitedKingdom(UUID actorPlayer, UUID senior) {
        if (!isLeader(factions.byId(senior), actorPlayer)) return LeaderGate.REFUSAL;
        return proposeUnitedKingdom(senior);
    }

    public String confirmUnitedKingdom(UUID junior) {
        UnionRec u = data.unionInvolving(junior);
        if (u == null || !u.junior.equals(junior)) return "Your faction is not the junior partner of a union.";
        Long when = unitePending.get(u.senior);
        if (when == null || today() - when > 3) return "No live United Kingdom proposal stands (they lapse after 3 days).";
        if (!unitedKingdomUnlocked(u)) return "The union no longer meets the conditions.";
        // Snapshot Crown state before the one irreversible act in this plugin.
        try {
            File dir = plugin.getDataFolder();
            File live = new File(dir, "crown.yml");
            if (live.exists()) java.nio.file.Files.copy(live.toPath(),
                    new File(dir, "crown-backup-unitedkingdom-" + System.currentTimeMillis() + ".yml").toPath());
        } catch (Exception e) { return "Backup failed (" + e.getMessage() + ") — merge aborted, nothing changed."; }
        // §C11: the junior's charter is ARCHIVED, not destroyed — into
        // the senior constitution's own archive where the Factions seam
        // allows; Crown's charter record below stands either way, so
        // heraldry and history can always find it.
        boolean charterArchived = factions.archiveJuniorCharter(junior, u.senior);
        String summary = factions.constitutionSummary(junior);
        String[] govDoc = summary.isEmpty() ? new String[]{"", ""} : summary.split("/", 2);
        data.archivedCharters.add(junior + "|" + u.senior + "|" + today() + "|" + govDoc[0] + "|" + (govDoc.length > 1 ? govDoc[1] : ""));
        if (!factions.mergeFactions(junior, u.senior)) return "The Factions-level merge failed — the realms stand unmerged. See the server log."
                + (charterArchived ? " (The charter snapshot already rests in the senior's archive; it is inert there.)" : "");
        unitePending.remove(u.senior);
        u.status = "MERGED";
        SubjectRec link = data.subjectOf(junior);
        if (link != null) link.status = "ENDED";
        for (SubjectRec s : data.subjects) if (s.overlord.equals(junior) && !"ENDED".equals(s.status)) s.overlord = u.senior;
        for (ClaimRec c : data.claims) {
            if (c.holder.equals(junior)) c.holder = u.senior;
            if (c.targetFaction.equals(junior)) c.targetFaction = u.senior;
        }
        for (OccupationRec o : data.occupations) if (o.holder.equals(junior)) o.holder = u.senior;
        addPrestige(u.senior, prestigeOf(junior), "inheritance of the union");
        data.prestige.remove(junior.toString());
        data.exhaustion.remove(junior.toString());
        siblings.notifyRegaliaEnthroned(u.senior, "the United Kingdom proclamation");
        core.annals("UNITED_KINGDOM", nameOf(u.senior) + " and " + nameOf(junior) + " become ONE REALM — the United Kingdom of "
                + nameOf(u.senior) + ". Claims pooled, peoples kept, the junior charter archived with honour"
                + (charterArchived ? " in the senior constitution's archive." : " in Crown's charter record.")
                + " The heir's arms quarter both houses (Annals: union " + u.sovereignName + ", day " + today() + ").");
        notifyLeader(u.senior, "The United Kingdom is proclaimed. Two crowns, one realm.");
        save();
        return "The United Kingdom is proclaimed. Your people are now citizens of " + nameOf(u.senior)
                + "; your charter is archived, your homes and faiths untouched.";
    }

    /** Leader-gated twin of {@link #confirmUnitedKingdom} (1.2.5 parity fix) — see {@link #respondProposal(UUID, UUID, String, boolean)}. */
    public String confirmUnitedKingdom(UUID actorPlayer, UUID junior) {
        if (!isLeader(factions.byId(junior), actorPlayer)) return LeaderGate.REFUSAL;
        return confirmUnitedKingdom(junior);
    }

    // ==================================================================
    // PHASE 10 PUBLIC WRITE APIs (consumed reflectively by Schemes,
    // Artifacts, Factions and Companies — signatures are contracts).
    // Every write lands in Crown's OWN stores/ledger: legitimacy moves
    // ONLY as ledger events (§C4 invariant intact — there is still no
    // path that sets or adds a legitimacy VALUE from outside).
    // ==================================================================

    /**
     * THE legitimacy append (canonical name; Artifacts A5.1b, Factions
     * R37): append ONE priced event of a KNOWN class to the ledger.
     * Crown prices the class from its config (LegitimacyEvents); the
     * caller supplies only class + context. Unknown classes are
     * refused (false) — the closed set is the anti-grind wall.
     */
    public boolean recordLegitimacyEvent(UUID factionId, String eventClass, String context) {
        if (factionId == null || eventClass == null) return false;
        String cls = eventClass.toUpperCase();
        java.util.Map<String, Double> overrides = new java.util.HashMap<>();
        for (String known : com.argutus.crown.logic.LegitimacyEvents.KNOWN_CLASSES) {
            double v = plugin.getConfig().getDouble("legitimacy.event." + known, Double.NaN);
            if (!Double.isNaN(v)) overrides.put(known, v);
        }
        if ("DISCOVERY".equals(cls)) {
            double v = cfg("charters.legitimacy-discovery-event", 2);
            overrides.put("DISCOVERY", v);
        }
        double delta = com.argutus.crown.logic.LegitimacyEvents.price(cls, overrides);
        if (Double.isNaN(delta)) return false;
        data.addLegitimacyEvent(factionId, today(), delta, cls, context == null ? "" : context);
        save();
        return true;
    }

    /** Alias probed by Artifacts/Factions — delegates to the canonical append. */
    public boolean appendLegitimacyEvent(UUID factionId, String eventClass, String context) {
        return recordLegitimacyEvent(factionId, eventClass, context);
    }

    /** Alias probed by Artifacts — delegates to the canonical append. */
    public boolean recordCrownEvent(UUID factionId, String eventClass, String context) {
        return recordLegitimacyEvent(factionId, eventClass, context);
    }

    /**
     * Dedicated R37 event method (Factions files TRADITION_REPUDIATED
     * through the plugin-level (UUID,String,String) append; this is the
     * manager-level twin it may also bind). Additive — Factions' older
     * adminLegitimacyEvent fallback path keeps working unchanged.
     */
    public boolean fileTraditionRepudiated(UUID factionId, String traditionId) {
        return recordLegitimacyEvent(factionId, "TRADITION_REPUDIATED",
                "founding tradition repudiated: " + (traditionId == null ? "" : traditionId));
    }

    /**
     * Schemes' sized legitimacy door: file ONE ledger event with the
     * delta Schemes sized under its own rules (Undermine). Still a
     * ledger EVENT through Crown's own append — never a score write.
     */
    public boolean fileLegitimacyEvent(UUID factionId, String cause, double size) {
        if (factionId == null || cause == null || cause.isBlank() || size == 0) return false;
        data.addLegitimacyEvent(factionId, today(), size, cause.toUpperCase(), "filed by a sibling system");
        save();
        return true;
    }

    /** Alias probed by Schemes — delegates to fileLegitimacyEvent. */
    public boolean addLegitimacyEvent(UUID factionId, String cause, double size) {
        return fileLegitimacyEvent(factionId, cause, size);
    }

    /**
     * Schemes Fabricate Claim mint: create a §C2 FABRICATED claim in
     * Crown's store through Crown's own claim path. Returns the claim
     * id (an existing identical claim's id when one already stands).
     */
    public String createFabricatedClaim(UUID holder, UUID target, String claimKey, String qualityTier) {
        if (holder == null || target == null || claimKey == null || claimKey.isBlank()) return "";
        for (ClaimRec c : data.claims)
            if (c.holder.equals(holder) && c.claimKey.equals(claimKey)) return c.id;
        ClaimRec c = new ClaimRec("C-" + (++data.claimSeq), holder, target, claimKey, "FABRICATED", today());
        data.claims.add(c);
        save();
        plugin.getLogger().info("Fabricated claim minted via the Schemes seam: " + c.id + " for " + holder
                + " on " + claimKey + " (quality " + (qualityTier == null ? "" : qualityTier) + ").");
        return c.id;
    }

    /** Alias probed by Schemes. */
    public String mintFabricatedClaim(UUID holder, UUID target, String claimKey, String qualityTier) {
        return createFabricatedClaim(holder, target, claimKey, qualityTier);
    }

    /** Alias probed by Schemes. */
    public String addFabricatedClaim(UUID holder, UUID target, String claimKey, String qualityTier) {
        return createFabricatedClaim(holder, target, claimKey, qualityTier);
    }

    /** Schemes late-exposure door: destroy a claim in Crown's store by claim id (or claim key). */
    public boolean destroyClaim(String claimId) {
        if (claimId == null || claimId.isBlank()) return false;
        boolean removed = data.claims.removeIf(c -> c.id.equalsIgnoreCase(claimId) || c.claimKey.equals(claimId));
        if (removed) save();
        return removed;
    }

    /** Alias probed by Schemes. */
    public boolean removeClaim(String claimId) { return destroyClaim(claimId); }

    /** Alias probed by Schemes. */
    public boolean voidClaim(String claimId) { return destroyClaim(claimId); }

    /**
     * Schemes R55: grant the victim of an exposed forgery an
     * annexation-grade casus belli — recorded in Crown's CB ledger and
     * made actionable as a claim chip (a pressing claim on the
     * fabricator's heartland, NOT limited to the stolen land).
     */
    public boolean grantCasusBelli(UUID victim, UUID fabricator, String reason) {
        if (victim == null || fabricator == null) return false;
        data.casusBelli.add(victim + "|" + fabricator + "|" + today() + "|" + (reason == null ? "" : reason.replace("|", "/")));
        data.claimChips.merge(victim.toString(), 1, Integer::sum);
        core.annals("CASUS_BELLI", nameOf(victim) + " holds an annexation-grade casus belli against "
                + nameOf(fabricator) + " — " + (reason == null ? "" : reason) + ".");
        notifyLeader(victim, "An annexation-grade casus belli is yours against " + nameOf(fabricator)
                + " (a claim chip has been granted — /crown chip).");
        save();
        return true;
    }

    /** Alias probed by Schemes. */
    public boolean addCasusBelli(UUID victim, UUID fabricator, String reason) {
        return grantCasusBelli(victim, fabricator, reason);
    }

    /** Alias probed by Schemes. */
    public boolean recordCasusBelli(UUID victim, UUID fabricator, String reason) {
        return grantCasusBelli(victim, fabricator, reason);
    }

    /** The R55 grant under its Schemes-side name. */
    public boolean grantAnnexationCasusBelli(UUID victim, UUID fabricator, String reason) {
        return grantCasusBelli(victim, fabricator, reason);
    }

    /**
     * Companies §18.8 consumption: a sovereign default lands in the
     * legitimacy ledger as a priced SOVEREIGN_DEFAULT event — through
     * the ledger, never a score touch. Direct API form.
     */
    public boolean recordSovereignDefault(UUID factionId, String detail) {
        return recordLegitimacyEvent(factionId, "SOVEREIGN_DEFAULT",
                detail == null || detail.isBlank() ? "sovereign loan default (§18.8)" : detail);
    }

    /**
     * Companies §18.8 consumption, theater form: consume one structured
     * "CROWN_EVENT|type=sovereign_default|faction=<name>|detail=<text>"
     * line (the exact line Companies 1.1.0 emits) into the ledger.
     * Returns true when the line was a Crown sovereign-default event
     * and the faction resolved. COMPANY_EVENT lines are Justice's
     * pattern and are refused here.
     */
    public boolean consumeCrownEventLine(String line) {
        String[] parsed = com.argutus.crown.logic.LegitimacyEvents.parseCrownEventLine(line);
        if (parsed == null) return false;
        for (var f : factions.allFactions())
            if (f.name().equalsIgnoreCase(parsed[0])) return recordSovereignDefault(f.id(), parsed[1]);
        plugin.getLogger().warning("CROWN_EVENT sovereign_default named an unknown faction: " + parsed[0]);
        return false;
    }

    // ---- admin / RCON surface ----
    public String adminSubject(UUID subject, UUID overlord, String type, String origin) {
        var sInfo = factions.byId(subject);
        if (sInfo == null || factions.byId(overlord) == null) return "Unknown faction.";
        if (data.subjectOf(subject) != null) return nameOf(subject) + " already has an overlord.";
        data.subjects.add(new SubjectRec(subject, overlord, type, origin, today(), tributeFor(type, sInfo.claimCount())));
        save();
        return nameOf(subject) + " is now a " + type.toLowerCase() + " of " + nameOf(overlord) + ".";
    }

    public String adminEndSubject(UUID subject) {
        SubjectRec rec = data.subjectOf(subject);
        if (rec == null) return nameOf(subject) + " has no overlord.";
        rec.status = "ENDED";
        save();
        return nameOf(subject) + " freed by admin act.";
    }

    public String adminLegitimacyEvent(UUID faction, double delta, String detail) {
        data.addLegitimacyEvent(faction, today(), delta, "ADMIN", detail);
        save();
        return "Ledger event appended for " + nameOf(faction) + " (" + delta + "). Legitimacy now "
                + (int) legitimacy(faction) + " (" + legitimacyBand(faction) + ").";
    }

    // ---- BlueMap layers (§C7) ----
    public void refreshMapModes() {
        if (!factions.available() || !blueMap.available()) return;
        Map<String, List<com.argutus.crown.hook.BlueMapHook.MarkerSpec>> sets = new HashMap<>();
        List<FactionsHook.FactionInfo> all = factions.allFactions();
        Map<UUID, FactionsHook.FactionInfo> byId = new HashMap<>();
        for (var f : all) byId.put(f.id(), f);
        List<com.argutus.crown.hook.BlueMapHook.MarkerSpec> faithLayer = new ArrayList<>();
        List<com.argutus.crown.hook.BlueMapHook.MarkerSpec> claimsLayer = new ArrayList<>();
        List<com.argutus.crown.hook.BlueMapHook.MarkerSpec> unrest = new ArrayList<>();
        List<com.argutus.crown.hook.BlueMapHook.MarkerSpec> exhaustionLayer = new ArrayList<>();
        for (var f : all) {
            String faithName = "";
            String sf = faith.stateFaithOf(f.id());
            if (!sf.isEmpty()) faithName = faith.religionName(sf);
            else {
                String mf = faith.majorityFaithOf(f.id());
                if (!mf.isEmpty()) faithName = faith.religionName(mf) + " (majority)";
            }
            for (String key : f.claims()) {
                double[] xz = chunkCenter(key);
                if (xz == null) continue;
                if (!faithName.isEmpty())
                    faithLayer.add(new com.argutus.crown.hook.BlueMapHook.MarkerSpec("fai:" + key, f.name() + " — " + faithName, xz[0], 70, xz[1]));
                if (isCore(f.id(), key))
                    claimsLayer.add(new com.argutus.crown.hook.BlueMapHook.MarkerSpec("core:" + key, "Core of " + f.name(), xz[0], 70, xz[1]));
            }
            if (factions.isAtWar(f.id()) && f.homeClaimKey() != null) {
                double[] xz = chunkCenter(f.homeClaimKey());
                if (xz != null) {
                    String band = ExhaustionMath.band(exhaustionOf(f.id()), cfg("exhaustion.band-high", 50), cfg("exhaustion.band-extreme", 80));
                    exhaustionLayer.add(new com.argutus.crown.hook.BlueMapHook.MarkerSpec("exh:" + f.id(),
                            "Est. exhaustion: " + f.name() + " — " + band + " (estimate)", xz[0], 70, xz[1]));
                }
            }
        }
        for (ClaimRec c : data.claims) {
            double[] xz = chunkCenter(c.claimKey);
            if (xz == null) continue;
            claimsLayer.add(new com.argutus.crown.hook.BlueMapHook.MarkerSpec("claim:" + c.id,
                    nameOf(c.holder) + " claims this land (" + c.kind + ") from " + nameOf(c.targetFaction), xz[0], 70, xz[1]));
        }
        for (OccupationRec o : data.occupations) {
            double[] xz = chunkCenter(o.claimKey);
            if (xz == null) continue;
            unrest.add(new com.argutus.crown.hook.BlueMapHook.MarkerSpec("occ:" + o.claimKey,
                    "Est. unrest: held by " + nameOf(o.holder) + " — settling " + (int) o.settling + "% (estimate)", xz[0], 70, xz[1]));
        }
        if (!faithLayer.isEmpty()) sets.put("Faith", faithLayer);
        if (!claimsLayer.isEmpty()) sets.put("Claims & Cores", claimsLayer);
        if (!unrest.isEmpty()) sets.put("Est. Unrest", unrest);
        if (!exhaustionLayer.isEmpty()) sets.put("Est. Exhaustion", exhaustionLayer);
        blueMap.refresh(sets);
        // §C12.11 FRONTIER shading: chartered ground is a public fact;
        // discovery pins NEVER appear here (§C12.6 — locations are private).
        blueMap.refreshShapes("Frontier", charters.frontierShapes());
        refreshPoliticalLayer();
    }

    /**
     * THE POLITICAL LAYER (Tyler 2026-11-27: "make sure factions show up
     * on bluemap" — a hard deliverable, not a mode among modes). Every
     * faction's claims drawn as filled territory in that faction's colour,
     * labelled with its name. Factions carries no colour field, so the
     * colour is DERIVED: a stable HSL hue from the faction's UUID — the
     * same faction gets the same colour on every boot, on both servers.
     * Subjects are shaded: thinner fill, and a border in their overlord's
     * colour. Refreshed on a short cadence (see startScheduler) so claim
     * changes show up live — no restart ever required for the map to
     * tell the truth.
     */
    public void refreshPoliticalLayer() {
        if (!factions.available() || !blueMap.available()) return;
        List<com.argutus.crown.hook.BlueMapHook.ShapeSpec> shapes = new ArrayList<>();
        for (var f : factions.allFactions()) {
            SubjectRec sub = data.subjectOf(f.id());
            int rgb = factionColorRgb(f.id());
            int line = sub != null ? factionColorRgb(sub.overlord) : -1;
            double alpha = sub != null ? 0.30 : 0.45;
            String label = f.name() + (sub != null ? " (" + sub.type.toLowerCase() + " of " + nameOf(sub.overlord) + ")" : "");
            for (String key : f.claims()) {
                String[] p = key.split(":");
                if (p.length != 3) continue;
                try {
                    int cx = Integer.parseInt(p[1]), cz = Integer.parseInt(p[2]);
                    shapes.add(new com.argutus.crown.hook.BlueMapHook.ShapeSpec("terr:" + key, label,
                            cx * 16.0, cz * 16.0, cx * 16.0 + 16, cz * 16.0 + 16, rgb, line, alpha));
                } catch (NumberFormatException ignored) {}
            }
        }
        blueMap.refreshShapes("Political", shapes);
    }

    /** Deterministic per-faction colour: hue from the UUID, fixed S/L. */
    static int factionColorRgb(UUID id) {
        int hue = (id.hashCode() & 0x7fffffff) % 360;
        double s = 0.55, l = 0.55;
        double c = (1 - Math.abs(2 * l - 1)) * s;
        double x = c * (1 - Math.abs((hue / 60.0) % 2 - 1));
        double m = l - c / 2;
        double r, g, b;
        if (hue < 60) { r = c; g = x; b = 0; }
        else if (hue < 120) { r = x; g = c; b = 0; }
        else if (hue < 180) { r = 0; g = c; b = x; }
        else if (hue < 240) { r = 0; g = x; b = c; }
        else if (hue < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return ((int) ((r + m) * 255) << 16) | ((int) ((g + m) * 255) << 8) | (int) ((b + m) * 255);
    }

    private static double[] chunkCenter(String claimKey) {
        if (claimKey == null) return null;
        String[] p = claimKey.split(":");
        if (p.length != 3) return null;
        try {
            int cx = Integer.parseInt(p[1]), cz = Integer.parseInt(p[2]);
            return new double[]{cx * 16.0 + 8, cz * 16.0 + 8};
        } catch (NumberFormatException e) { return null; }
    }

    // ---- small helpers ----
    static String pairKey(UUID a, UUID b) {
        String x = a.toString(), y = b.toString();
        return x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
    }

    static UUID parseUuid(String s) {
        if (s == null) return null;
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    static double parseD(String s) { try { return Double.parseDouble(s); } catch (Exception e) { return 0; } }
    static long parseL(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }
}
