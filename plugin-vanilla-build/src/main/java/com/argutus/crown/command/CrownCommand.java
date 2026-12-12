package com.argutus.crown.command;

import com.argutus.crown.CrownManager;
import com.argutus.crown.gui.CrownHub;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.ConfirmGate;
import com.argutus.crown.logic.ExhaustionMath;
import com.argutus.crown.logic.MissionTrees;
import com.argutus.crown.logic.OccupationMath;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.DiscoveryRec;
import com.argutus.crown.model.OccupationRec;
import com.argutus.crown.model.SubjectRec;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /crown text command — INTERFACE LAW: full parity with the CrownHub
 * GUI. Every action the GUI offers exists here with the same effect;
 * readouts mirror the panels. Admin subcommands (argutuscrown.admin /
 * console) cover status, the daily cycle, subject/claim surgery and
 * legitimacy LEDGER events (the only admin path — it appends to the
 * ledger like any other event; there is no score setter, by design).
 */
public final class CrownCommand implements CommandExecutor, TabCompleter {

    private final CrownHub hub;
    private final CrownManager manager;
    // 1.2.6 GUI-flow fix (audit S1): the text leg's confirm state —
    // the same ConfirmGate the GUI confirm screen shares.
    private final ConfirmGate confirms = new ConfirmGate();
    private static final long TEXT_CONFIRM_WINDOW_MS = 30_000L;

    public CrownCommand(CrownHub hub, CrownManager manager) {
        this.hub = hub;
        this.manager = manager;
    }

    /**
     * Repeat-to-confirm (1.2.6, audit S1): the text leg had no
     * confirmation step anywhere either — /crown renounce executed
     * on the first run, exactly as the GUI row click did. An
     * irreversible now arms on its first run (explaining itself,
     * doing nothing) and executes only on a repeat within 30
     * seconds — the Factions repeat-to-confirm pattern, on the
     * shared ConfirmGate.
     */
    private boolean confirmText(Player p, String key, String what) {
        if (confirms.repeat(p.getUniqueId() + "|" + key, System.currentTimeMillis(), TEXT_CONFIRM_WINDOW_MS)) return true;
        p.sendMessage("§e[Crown] " + what + " — repeat the command within 30 seconds to confirm. Nothing has been done yet.");
        return false;
    }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private FactionsHook.FactionInfo resolveFaction(String nameOrUuid) {
        if (nameOrUuid == null) return null;
        try { var byUuid = manager.factions().byId(UUID.fromString(nameOrUuid)); if (byUuid != null) return byUuid; }
        catch (IllegalArgumentException ignored) {}
        for (var f : manager.factions().allFactions())
            if (f.name().equalsIgnoreCase(nameOrUuid)) return f;
        return null;
    }

    private boolean requireLeader(CommandSender sender, FactionsHook.FactionInfo f) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§7[Crown] Console uses /crown admin …"); return false; }
        if (f == null) { sender.sendMessage("§c[Crown] You are not in a faction."); return false; }
        if (!manager.isLeader(f, p.getUniqueId())) { sender.sendMessage("§c[Crown] Only your faction leader can do that."); return false; }
        return true;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) { sender.sendMessage("§7[Crown] Players use /crown in game; console: /crown admin status"); return true; }
        var f = factionOf(p);
        if (args.length == 0) { hub.openHub(p); return true; }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "help" -> help(p);
            case "status" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                var target = args.length > 1 ? resolveFaction(args[1]) : f;
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                status(p, target);
            }
            case "diplomacy" -> hub.openDiplomacy(p);
            case "subjects" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                var d = manager.data();
                SubjectRec bond = d.subjectOf(f.id());
                if (bond != null && "UNION".equals(bond.type))
                    p.sendMessage("§6[Crown] PERSONAL UNION: §f" + manager.nameOf(bond.overlord)
                            + " §7wears your crown too — no tribute, mutual defence automatic, your government and constitution your own (" + bond.status + ")");
                else if (bond != null) p.sendMessage("§e[Crown] You answer to §f" + manager.nameOf(bond.overlord)
                        + " §7(" + bond.type + ", liberty desire " + (int) bond.libertyDesire + ", tribute " + (int) bond.tributeDaily + "/day, " + bond.status + ")");
                var mine = d.subjectsOf(f.id());
                if (mine.isEmpty() && bond == null) p.sendMessage("§7[Crown] No subjects, no overlord. A lonely crown.");
                for (SubjectRec s : mine) {
                    if ("UNION".equals(s.type)) {
                        p.sendMessage("§6[Crown] §f" + manager.nameOf(s.subject) + " §7— PERSONAL UNION partner, " + s.status
                                + " (no tribute; mutual defence automatic)");
                        continue;
                    }
                    p.sendMessage("§e[Crown] §f" + manager.nameOf(s.subject) + " §7— " + s.type + ", " + s.status
                            + ", liberty " + (int) s.libertyDesire + ", tribute " + (int) s.tributeDaily + "/day"
                            + (s.arrears > 0 ? ", arrears " + (int) s.arrears : "")
                            // 1.2.5 parity (full-audit V2): the GUI subject rows
                            // mark a running integration; the text leg omitted it.
                            + (s.integrationStartDay >= 0 ? ", integration under way" : ""));
                }
            }
            case "propose" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown propose <subjugate|protection|union> <faction> [type|sovereign name]"); return true; }
                var target = resolveFaction(args[2]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                switch (args[1].toLowerCase()) {
                    case "subjugate" -> p.sendMessage("§e[Crown] " + manager.propose(f.id(), target.id(), "SUBJUGATION",
                            args.length > 3 ? args[3].toUpperCase() : "VASSAL", "", false));
                    case "protection" -> p.sendMessage("§e[Crown] " + manager.propose(f.id(), target.id(), "PROTECTION",
                            args.length > 3 ? args[3].toUpperCase() : "VASSAL", "", false));
                    case "union" -> {
                        if (args.length < 4) { p.sendMessage("§7[Crown] Usage: /crown propose union <faction> <sovereign name>"); return true; }
                        String sovereign = String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
                        p.sendMessage("§e[Crown] " + manager.propose(f.id(), target.id(), "UNION", "VASSAL", sovereign, false));
                    }
                    default -> p.sendMessage("§7[Crown] Kinds: subjugate, protection, union.");
                }
            }
            case "proposals" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                boolean any = false;
                for (var pr : manager.data().proposals) {
                    if (!"PENDING".equals(pr.status)) continue;
                    // 1.2.5 parity (full-audit V10): the GUI proposal rows print
                    // the bond on the table (subject type / union sovereign)
                    // and the expiry day; the text leg omitted both.
                    String terms = "UNION".equals(pr.kind) ? "sovereign " + pr.sovereignName : "as " + pr.subjectType;
                    if (pr.toFaction.equals(f.id())) { any = true; p.sendMessage("§a[Crown] " + pr.id + " INCOMING " + pr.kind + " from " + manager.nameOf(pr.fromFaction) + " — " + terms + ", expires day " + pr.expiresDay + " — /crown accept " + pr.id + " · /crown decline " + pr.id); }
                    else if (pr.fromFaction.equals(f.id())) { any = true; p.sendMessage("§7[Crown] " + pr.id + " outgoing " + pr.kind + " to " + manager.nameOf(pr.toFaction) + " — " + terms + ", expires day " + pr.expiresDay); }
                }
                if (!any) p.sendMessage("§7[Crown] No proposals on any table.");
            }
            case "accept", "decline" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown " + sub + " <proposal id> (see /crown proposals)"); return true; }
                // 1.2.6 (audit S1): accepting creates a bond — it
                // confirms; declining stays one step, as in the GUI.
                if (sub.equals("accept") && !confirmText(p, "accept:" + args[1], "Accept proposal " + args[1])) return true;
                p.sendMessage("§e[Crown] " + manager.respondProposal(f.id(), args[1], sub.equals("accept")));
            }
            case "release", "integrate", "reassert" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown " + sub + " <subject faction>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                // 1.2.8 (shipped-code audit NEW-4): reassert's arm
                // names its treasury cost — reassertCost(), the read
                // reassert() charges — as the GUI confirm now does.
                if (!confirmText(p, sub + ":" + target.id(), sub + " " + target.name()
                        + (sub.equals("reassert") ? " (costs " + (int) manager.reassertCost() + " from your treasury, paid to the subject realm's treasury)" : ""))) return true;
                String result = switch (sub) {
                    case "release" -> manager.releaseSubject(f.id(), target.id());
                    case "integrate" -> manager.startIntegration(f.id(), target.id());
                    default -> manager.reassert(f.id(), target.id());
                };
                p.sendMessage("§e[Crown] " + result);
            }
            case "claims" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                var mine = manager.data().claimsOf(f.id());
                if (mine.isEmpty()) p.sendMessage("§7[Crown] You press no claims. History, holy ground, missions and forgery provide them.");
                for (ClaimRec c : mine)
                    p.sendMessage("§e[Crown] §f" + c.id + " §7claim on " + manager.nameOf(c.targetFaction) + " at " + c.claimKey + " (" + c.kind + ", since day " + c.createdDay + ")");
                // 1.2.5 parity (full-audit V3): fabrications in progress
                // were readable only in the GUI Claims window — the text
                // leg now lists them from the same records.
                for (var fab : manager.data().fabrications)
                    if (fab.faction.equals(f.id()))
                        p.sendMessage("§7[Crown] Forging a claim on §f" + manager.nameOf(fab.targetFaction) + " §7at " + fab.claimKey + " — completes day " + fab.completesDay);
                p.sendMessage("§7[Crown] Claim chips: " + manager.data().claimChips.getOrDefault(f.id().toString(), 0));
            }
            case "fabricate" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown fabricate <faction> <claim key world:x:z>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                // 1.2.7 tail fix (re-audit NEW-1, closing S1): the
                // text twin of the GUI fix — fabrication spends the
                // treasury, so the command asks twice, at the quoted
                // fee (fabricationCost(), the read fabricate charges).
                if (!confirmText(p, "fabricate:" + target.id() + ":" + args[2],
                        "Fabricate a claim on " + target.name() + " at " + args[2]
                                + " for " + (int) manager.fabricationCost())) return true;
                p.sendMessage("§e[Crown] " + manager.fabricate(f.id(), target.id(), args[2]));
            }
            case "renounce" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown renounce <claim id> (see /crown claims)"); return true; }
                // 1.2.6 (audit L2): the text twin of the GUI fix — a
                // renounce is forever, so the command asks twice.
                if (!confirmText(p, "renounce:" + args[1], "Renounce claim " + args[1])) return true;
                p.sendMessage("§e[Crown] " + manager.renounceClaim(f.id(), args[1]));
            }
            case "chip" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown chip <faction>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                // 1.2.6 (audit L3): the text twin — spending a chip confirms.
                if (!confirmText(p, "chip:" + target.id(), "Spend a claim chip on " + target.name())) return true;
                p.sendMessage("§e[Crown] " + manager.spendChip(f.id(), target.id()));
            }
            case "war" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                warText(p, f);
            }
            case "missions" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                missionsText(p, f);
            }
            case "occupation" -> {
                if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                occupationText(p, f);
            }
            case "coalition" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("join")) {
                    if (!requireLeader(p, f)) return true;
                    if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown coalition join <coalition id>"); return true; }
                    if (!confirmText(p, "coalition:" + args[2], "Join coalition " + args[2])) return true;
                    p.sendMessage("§e[Crown] " + manager.joinCoalition(f.id(), args[2]));
                } else {
                    if (f == null) { p.sendMessage("§c[Crown] You are not in a faction."); return true; }
                    coalitionText(p, f);
                }
            }
            case "unions" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("list")) {
                    boolean any = false;
                    for (var u : manager.data().unions) {
                        if (!"ACTIVE".equals(u.status)) continue;
                        any = true;
                        p.sendMessage("§6[Crown] PERSONAL UNION: §f" + manager.nameOf(u.senior) + " §7(senior) + §f"
                                + manager.nameOf(u.junior) + " §7(junior) under " + u.sovereignName
                                + " — age " + (CrownManager.today() - u.sinceDay) + "d, strain " + (int) u.strain
                                + ", United Kingdom " + (manager.unitedKingdomUnlocked(u) ? "UNLOCKED" : "locked"));
                    }
                    if (!any) p.sendMessage("§7[Crown] No personal unions stand in the world.");
                    // 1.2.5 parity (full-audit V4): the world's ACTIVE
                    // pretenders were readable only in the GUI Unions
                    // window — a text player could not even learn a
                    // pretender's id except through fund's completion.
                    // The same set the GUI presents (other factions'
                    // pretenders), with the id fund() takes.
                    for (var pr : manager.data().pretenders) {
                        if (!"ACTIVE".equals(pr.status)) continue;
                        if (f != null && pr.faction.equals(f.id())) continue;
                        p.sendMessage("§c[Crown] PRETENDER §f" + pr.id + "§7: " + pr.claimantName + " vs " + manager.nameOf(pr.faction)
                                + " — claim strength " + (int) pr.strength + ", foreign funding " + (int) pr.fundingTotal
                                // 1.2.8 (audit NEW-3): the fund step price rides the list line too.
                                + " · fund step " + (int) manager.pretenderFundStep()
                                + " · /crown fund " + pr.id);
                    }
                } else if (args.length > 1 && args[1].equalsIgnoreCase("info")) {
                    var target = args.length > 2 ? resolveFaction(args[2]) : f;
                    if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                    var u = manager.data().unionInvolving(target.id());
                    if (u == null) { p.sendMessage("§7[Crown] " + target.name() + " stands in no personal union."); return true; }
                    boolean senior = u.senior.equals(target.id());
                    p.sendMessage("§6[Crown] Personal union of §f" + manager.nameOf(u.senior) + " §7+ §f" + manager.nameOf(u.junior));
                    p.sendMessage("§7 Sovereign: §f" + u.sovereignName + " §7· " + target.name() + " is the " + (senior ? "SENIOR" : "JUNIOR") + " partner");
                    p.sendMessage("§7 Age: §f" + (CrownManager.today() - u.sinceDay) + " days §7· Strain: §f" + (int) u.strain
                            + " §7· Status: §f" + u.status);
                    p.sendMessage("§7 Law: no tribute · mutual defence automatic · the junior's separate wars need the sovereign's assent");
                    long exp = manager.warAssentExpiry(u.junior);
                    p.sendMessage("§7 War assent: §f" + (exp >= 0 ? "GRANTED until day " + exp : "not granted")
                            + " §7· United Kingdom: §f" + (manager.unitedKingdomUnlocked(u) ? "UNLOCKED (/crown unite)" : "locked — a full generation with legitimacy in both crowns"));
                } else if (args.length > 1 && args[1].equalsIgnoreCase("assent")) {
                    if (!requireLeader(p, f)) return true;
                    var u = manager.data().unionInvolving(f.id());
                    if (u == null || !u.senior.equals(f.id())) { p.sendMessage("§c[Crown] Only the senior partner's leader grants war assent."); return true; }
                    p.sendMessage("§e[Crown] " + manager.grantWarAssent(f.id(), u.junior));
                } else hub.openUnions(p);
            }
            case "charters" -> charters(p, f, args);
            case "unite" -> {
                if (!requireLeader(p, f)) return true;
                // 1.2.6 (audit S1): both United Kingdom steps confirm —
                // the confirm step's own command is not exempt.
                if (args.length > 1 && args[1].equalsIgnoreCase("confirm")) {
                    if (!confirmText(p, "unite:confirm", "Confirm the United Kingdom")) return true;
                    p.sendMessage("§e[Crown] " + manager.confirmUnitedKingdom(f.id()));
                } else {
                    if (!confirmText(p, "unite:propose", "Propose the United Kingdom")) return true;
                    p.sendMessage("§e[Crown] " + manager.proposeUnitedKingdom(f.id()));
                }
            }
            case "fund" -> {
                if (!requireLeader(p, f)) return true;
                // 1.2.8 (shipped-code audit NEW-3): the step price is
                // printed BEFORE the spend — the usage names it, the
                // unions list names it, and the command states it
                // ahead of the charge. Funding stays one-click (the
                // SPEC-named confirm exclusion); what it gains is the
                // price, from pretenderFundStep() — the read
                // fundPretender charges.
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown fund <pretender id> — one step costs " + (int) manager.pretenderFundStep() + " from your treasury (see /crown unions list)"); return true; }
                p.sendMessage("§e[Crown] One funding step: §f" + (int) manager.pretenderFundStep() + " §efrom your treasury.");
                p.sendMessage("§e[Crown] " + manager.fundPretender(f.id(), args[1]));
            }
            default -> help(p);
        }
        return true;
    }

    // ------------------------------------------------------------ §C12 charters (full text parity with the hub page)

    /**
     * A discovery's guest roster as names (1.2.5 parity, full-audit V6):
     * the GUI detail panel lists each guest by name; the text leg
     * printed only the count, so a text player could name and unname
     * guests but never read back WHO was named at a structure.
     */
    private static String guestNames(DiscoveryRec disc) {
        if (disc.guests.isEmpty()) return "none";
        List<String> names = new ArrayList<>();
        for (String g : disc.guests) {
            String n = null;
            try { n = org.bukkit.Bukkit.getOfflinePlayer(UUID.fromString(g)).getName(); } catch (Exception ignored) {}
            names.add(n != null ? n : g);
        }
        return String.join(", ", names);
    }

    private void charters(Player p, FactionsHook.FactionInfo f, String[] args) {
        var engine = manager.charters();
        var d = manager.data();
        if (args.length < 2) { hub.openCharters(p); return; }
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "list" -> {
                // 1.2.5 parity (full-audit V5): the GUI lists ONE combined
                // list — held charters first, then every non-held charter
                // as a public row. The text leg's old filter skipped
                // non-held charters unconditionally (its first condition
                // was dead code); it now walks the same combined list.
                boolean any = false;
                for (var c : d.charters) {
                    if (!engine.holderSide(p, c)) continue;
                    any = true;
                    p.sendMessage("§6[Crown] §f" + c.id + " §7" + c.clazz + " · " + c.world + " " + c.centerCx + "," + c.centerCz
                            + " r" + c.radius + " · " + c.state + " · until day " + c.expiryDay
                            + " · " + d.discoveriesOf(c.id).size() + " discoveries");
                }
                for (var c : d.charters) {
                    if (engine.holderSide(p, c)) continue;
                    any = true;
                    p.sendMessage("§7[Crown] §f" + c.id + " §7" + c.clazz + " · held by " + engine.holderDisplay(c)
                            + " · " + c.world + " " + c.centerCx + "," + c.centerCz
                            + " r" + c.radius + " · " + c.state + " · until day " + c.expiryDay
                            + " · " + d.discoveriesOf(c.id).size() + " discoveries · " + d.prospectsOf(c.id).size() + " prospects"
                            + " (not yours — /crown charters info " + c.id + ")");
                }
                if (!any) p.sendMessage("§7[Crown] No charters stand in the world. /crown charters issue <personal|standard|grand> [here|x,z]");
                p.sendMessage("§7 Frontier Bounty Fund: §f" + (int) d.bountyFund + " §7(fee-fed only — an empty fund pays nothing)");
            }
            case "info" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters info <id>"); return; }
                var c = d.charterById(args[2]);
                if (c == null) { p.sendMessage("§c[Crown] No such charter."); return; }
                p.sendMessage("§6[Crown] Charter §f" + c.id + " §7— " + c.clazz + ", held by " + engine.holderDisplay(c));
                p.sendMessage("§7 Region: §f" + c.world + " centre chunk " + c.centerCx + "," + c.centerCz + ", radius " + c.radius
                        + " §7· State: §f" + c.state + " §7· Days: §f" + c.issuedDay + " → " + c.expiryDay);
                p.sendMessage("§7 Discoveries: §f" + d.discoveriesOf(c.id).size()
                        + " §7· Prospects: §f" + d.prospectsOf(c.id).size());
                if (engine.holderSide(p, c))
                    for (var disc : d.discoveriesOf(c.id))
                        p.sendMessage("§7  " + disc.id + " " + disc.typeId + " at " + disc.ax + "," + disc.ay + "," + disc.az
                                + (disc.major ? " (MAJOR)" : " (minor)") + ", day " + disc.day
                                + ", guests: " + guestNames(disc) + (disc.pacified ? ", PACIFIED" : ""));
                else p.sendMessage("§7 Discovery locations are private to the holder (§C12.6).");
            }
            case "issue" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters issue <personal|standard|grand|company <id>> [here|chunkX,chunkZ]"); return; }
                String kind = args[2].toLowerCase();
                int restFrom = 3;
                String companyId = "";
                if (kind.equals("company")) {
                    if (args.length < 4) { p.sendMessage("§7[Crown] Usage: /crown charters issue company <company id> [here|chunkX,chunkZ]"); return; }
                    companyId = args[3];
                    restFrom = 4;
                }
                int cx = p.getLocation().getBlockX() >> 4, cz = p.getLocation().getBlockZ() >> 4;
                if (args.length > restFrom && !args[restFrom].equalsIgnoreCase("here")) {
                    String[] parts = args[restFrom].split(",");
                    try { cx = Integer.parseInt(parts[0]); cz = Integer.parseInt(parts[1]); }
                    catch (Exception e) { p.sendMessage("§7[Crown] Centre reads as chunkX,chunkZ (or 'here')."); return; }
                }
                // 1.2.6 (audit S1): issuing spends the class fee — the
                // command confirms, keyed on the full issue shape.
                // 1.2.7 (re-audit NEW-2): the company arm names its
                // fee — the STANDARD class fee issueCompany charges —
                // as the GUI prompt now does.
                // 1.2.8 (shipped-code audit NEW-2): the arm names the
                // fee for EVERY class — personal/standard/grand armed
                // blind while only the company arm named its fee. Each
                // figure reads the same classSpec the engine charges.
                String feeNote = switch (kind) {
                    case "personal" -> " (fee " + (int) engine.classSpec("PERSONAL").fee() + " from your purse)";
                    case "standard" -> " (fee " + (int) engine.classSpec("STANDARD").fee() + " from the faction treasury)";
                    case "grand" -> " (fee " + (int) engine.classSpec("GRAND").fee() + " from the faction treasury)";
                    case "company" -> " (license fee " + (int) engine.classSpec("STANDARD").fee() + ")";
                    default -> "";
                };
                if (!confirmText(p, "issue:" + String.join(" ", args), "Issue a " + kind + " charter" + feeNote)) return;
                String world = p.getWorld().getName();
                String result = switch (kind) {
                    case "personal" -> engine.issuePersonal(p, world, cx, cz);
                    case "standard", "grand" -> {
                        if (f == null) yield "You are not in a faction.";
                        yield engine.issueFaction(p, kind.toUpperCase(), world, cx, cz);
                    }
                    case "company" -> engine.issueCompany(p, companyId, world, cx, cz);
                    default -> "Classes: personal, standard, grand — or company <id> under license.";
                };
                p.sendMessage("§e[Crown] " + result);
            }
            case "renew" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters renew <id>"); return; }
                // 1.2.6 (audit S1/S3): the renewal charge confirms.
                double rq = engine.renewalQuote(args[2]);
                if (!confirmText(p, "renew:" + args[2], "Renew charter " + args[2] + (rq >= 0 ? " for " + (int) rq : ""))) return;
                p.sendMessage("§e[Crown] " + engine.renew(p, args[2]));
            }
            case "sell" -> {
                if (args.length < 5) { p.sendMessage("§7[Crown] Usage: /crown charters sell <id> <player|faction> <price> — opens an OFFER; the buyer's side must accept before any coin moves"); return; }
                double price;
                try { price = Double.parseDouble(args[4]); } catch (NumberFormatException e) { p.sendMessage("§c[Crown] Price must be a number."); return; }
                Player buyer = org.bukkit.Bukkit.getPlayerExact(args[3]);
                if (buyer != null) { p.sendMessage("§e[Crown] " + engine.offerSaleToPlayer(p, args[2], buyer, price)); return; }
                var bf = resolveFaction(args[3]);
                if (bf == null) { p.sendMessage("§c[Crown] No such player or faction."); return; }
                p.sendMessage("§e[Crown] " + engine.offerSaleToFaction(p, args[2], bf.id(), price));
            }
            case "offers" -> {
                // 1.2.8 (audit NEW-1): the offer book — what awaits your
                // answer, and what you have standing. A sale completes
                // only on the buyer side's accept; this is its ledger.
                var mine = engine.offersVisibleTo(p);
                if (mine.isEmpty()) { p.sendMessage("§7[Crown] No sale offers touch you."); return; }
                for (var o : mine) {
                    boolean awaiting = engine.offersAwaiting(p).contains(o);
                    boolean mineOpened = p.getUniqueId().toString().equals(o.openerKey);
                    p.sendMessage("§6[Crown] §f" + o.id + " §7— charter " + o.charterId + ", " + o.sellerName
                            + " → " + o.buyerName + ", §f" + (int) o.price + " §7· " + o.status
                            + (awaiting ? " §7· §aawaits YOUR answer: /crown charters accept " + o.id + " · decline " + o.id
                              : mineOpened && "OPEN".equals(o.status) ? " §7· yours — /crown charters withdraw " + o.id + " takes it back" : ""));
                }
            }
            case "accept" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters accept <offer id> (see /crown charters offers)"); return; }
                p.sendMessage("§e[Crown] " + engine.acceptSale(p, args[2]));
            }
            case "decline" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters decline <offer id> (see /crown charters offers)"); return; }
                p.sendMessage("§e[Crown] " + engine.declineSale(p, args[2]));
            }
            case "withdraw" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters withdraw <offer id> (see /crown charters offers)"); return; }
                p.sendMessage("§e[Crown] " + engine.withdrawSale(p, args[2]));
            }
            case "discoveries" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters discoveries <id>"); return; }
                var c = d.charterById(args[2]);
                if (c == null) { p.sendMessage("§c[Crown] No such charter."); return; }
                if (!engine.holderSide(p, c)) { p.sendMessage("§7[Crown] Discovery locations are private to the holder (§C12.6)."); return; }
                var list = d.discoveriesOf(c.id);
                if (list.isEmpty()) p.sendMessage("§7[Crown] Charter " + c.id + " has found nothing yet. Walk it.");
                for (var disc : list)
                    p.sendMessage("§e[Crown] §f" + disc.id + " §7" + disc.typeId + " at " + disc.world + " " + disc.ax + "," + disc.ay + "," + disc.az
                            + " (" + (disc.major ? "MAJOR" : "minor") + ", day " + disc.day + ", by "
                            + org.bukkit.Bukkit.getOfflinePlayer(disc.discoverer).getName() + ")"
                            + (disc.pacified ? " · PACIFIED" : "") + " · guests: " + guestNames(disc));
                for (String pr : d.prospects) if (pr.startsWith(c.id + "|")) {
                    String[] parts = pr.split("\\|", 4);
                    if (parts.length == 4) p.sendMessage("§7[Crown] Prospect: §f" + parts[2] + " §7near " + parts[3] + " (day " + parts[1] + ", approximate)");
                }
            }
            case "guest", "unguest" -> {
                if (args.length < 4) { p.sendMessage("§7[Crown] Usage: /crown charters " + sub + " <discovery id> <player>"); return; }
                Player guest = org.bukkit.Bukkit.getPlayerExact(args[3]);
                if (guest == null && sub.equals("unguest")) {
                    // 1.2.6 (audit S8): unname acts on the record — an
                    // offline guest is unnamed by name, as in the GUI.
                    var off = org.bukkit.Bukkit.getOfflinePlayer(args[3]);
                    if (off.hasPlayedBefore()) {
                        p.sendMessage("§e[Crown] " + engine.removeGuest(p, args[2], off.getUniqueId()));
                        return;
                    }
                }
                if (guest == null) { p.sendMessage("§c[Crown] That player is not online."); return; }
                p.sendMessage("§e[Crown] " + (sub.equals("guest")
                        ? engine.addGuest(p, args[2], guest) : engine.removeGuest(p, args[2], guest)));
            }
            case "release" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters release <discovery id> — release first refusal (compensation if a third party holds the ground)"); return; }
                p.sendMessage("§e[Crown] " + engine.releaseRefusal(p, args[2]));
            }
            case "buyclaim" -> {
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown charters buyclaim <discovery id> — buy a third party's claim over your find at its paid cost"); return; }
                // 1.2.6 (audit S1/S4): a treasury purchase confirms, at the quoted cost.
                double bq = engine.buyClaimQuote(args[2]);
                if (!confirmText(p, "buyclaim:" + args[2], "Buy the claim over discovery " + args[2]
                        + (bq >= 0 ? " for " + (int) bq : ""))) return;
                p.sendMessage("§e[Crown] " + engine.buyClaim(p, args[2]));
            }
            default -> p.sendMessage("§7[Crown] charters: list | info <id> | issue <class> [here|x,z] | renew <id> | sell <id> <buyer> <price> (an offer) | offers | accept <offer> | decline <offer> | withdraw <offer> | discoveries <id> | guest <discovery> <player> | unguest <discovery> <player> | release <discovery> | buyclaim <discovery>");
        }
    }

    // ------------------------------------------------------------ readouts (1.2.2 parity: these four were GUI redirects only)
    // Each mirrors its hub panel over the same manager reads — same data, same fog, same numbers.

    private void warText(Player p, FactionsHook.FactionInfo f) {
        double high = manager.plugin().getConfig().getDouble("exhaustion.band-high", 50);
        double extreme = manager.plugin().getConfig().getDouble("exhaustion.band-extreme", 80);
        boolean any = false;
        for (var w : manager.factions().wars()) {
            if (!w.active()) continue;
            UUID enemy = null;
            if (w.a().equals(f.id())) enemy = w.b();
            else if (w.b().equals(f.id())) enemy = w.a();
            if (enemy == null) continue;
            any = true;
            double mine = manager.exhaustionOf(f.id());
            double theirs = manager.exhaustionOf(enemy);
            double fog = manager.enemyFogWidth(f.id(), enemy);
            double[] band = ExhaustionMath.foggedBand(theirs, fog);
            p.sendMessage("§e[Crown] War with §f" + manager.nameOf(enemy));
            p.sendMessage("§7 Your exhaustion: §f" + (int) mine + " (" + ExhaustionMath.band(mine, high, extreme) + ")"
                    + " §7· Their exhaustion: §f~" + (int) band[0] + "–" + (int) band[1] + " (estimate — spies would narrow it)");
            p.sendMessage("§7 Score: §f" + (int) w.scoreFor(f.id()) + " — " + (int) w.scoreFor(enemy));
            if (mine >= extreme) p.sendMessage("§c[Crown] PEACE PRESSURE: CRITICAL — your people are near breaking.");
            else if (mine >= high) p.sendMessage("§e[Crown] Peace pressure is rising at home.");
            else p.sendMessage("§7 Your people endure.");
        }
        if (!any) p.sendMessage("§a[Crown] Your faction is at peace. Exhaustion: §f" + (int) manager.exhaustionOf(f.id()) + " (recovering)");
    }

    private void missionsText(Player p, FactionsHook.FactionInfo f) {
        manager.evaluateMissions(f, CrownManager.today());
        var d = manager.data();
        String treeId = d.missionTreeOf(f.id());
        MissionTrees.Tree tree = null;
        for (var t : MissionTrees.allTrees()) if (t.id().equalsIgnoreCase(treeId)) tree = t;
        if (tree == null) { p.sendMessage("§7[Crown] No mission tree assigned yet."); return; }
        p.sendMessage("§6[Crown] " + tree.name() + " §7— optional, reward-only; nothing here gates anything.");
        List<String> done = d.missionDoneOf(f.id());
        boolean frontier = true;
        for (MissionTrees.Node node : tree.nodes()) {
            boolean isDone = done.contains(node.id());
            p.sendMessage((isDone ? "§a[Crown] ✔ " : frontier ? "§e[Crown] ▶ " : "§7[Crown] · ") + node.name()
                    + " §7— goal: §f" + node.condition() + " ≥ " + (int) node.target()
                    + " §7· reward: §f" + node.rewardText());
            if (!isDone) frontier = false;
        }
    }

    private void occupationText(Player p, FactionsHook.FactionInfo f) {
        var d = manager.data();
        double garrisonBase = manager.plugin().getConfig().getDouble("occupation.garrison-base", 2.0);
        double bill = 0;
        boolean any = false;
        for (OccupationRec o : d.occupations) {
            if (!o.holder.equals(f.id())) continue;
            any = true;
            double g = OccupationMath.garrisonRequired(o.settling, o.foreignness, garrisonBase);
            bill += g;
            p.sendMessage("§e[Crown] §f" + o.claimKey + " §7— settling §f" + (int) o.settling + "%"
                    + " §7· garrison need §f" + String.format("%.1f", g) + " soldiers (the Director posts them)"
                    + " §7· taken from §f" + manager.nameOf(o.previousOwner));
        }
        if (!any) p.sendMessage("§7[Crown] You hold no occupied land.");
        p.sendMessage("§7[Crown] Total garrison bill: §f" + String.format("%.1f", bill)
                + " soldiers §7— unsettled land yields less and grows nothing; it settles on its own.");
        for (OccupationRec o : d.occupations) {
            if (o.previousOwner == null || !o.previousOwner.equals(f.id()) || o.holder.equals(f.id())) continue;
            p.sendMessage("§c[Crown] Your land §f" + o.claimKey + " §cis under " + manager.nameOf(o.holder)
                    + " — settling " + (int) o.settling + "% into their rule");
        }
    }

    private void coalitionText(Player p, FactionsHook.FactionInfo f) {
        var d = manager.data();
        boolean any = false;
        for (var c : d.coalitions) {
            if ("RESOLVED".equals(c.status)) continue;
            boolean mine = c.target.equals(f.id());
            boolean member = c.members.contains(f.id());
            boolean invited = c.invited.contains(f.id());
            if (!mine && !member && !invited) continue;
            any = true;
            List<String> names = new ArrayList<>();
            for (UUID m : c.members) names.add(manager.nameOf(m));
            p.sendMessage((mine ? "§c[Crown] " : "§e[Crown] ") + c.id + " — coalition against §f" + manager.nameOf(c.target)
                    + " §7· " + c.status + " · members: §f" + (names.isEmpty() ? "none yet" : String.join(", ", names)));
            if (invited) p.sendMessage("§a[Crown] You are invited — /crown coalition join " + c.id + " (the leader's hand)");
            else if (mine) p.sendMessage("§7[Crown] It is aimed at you. Infamy " + (int) manager.infamyOf(f.id())
                    + " — let it cool below the line and this dissolves.");
            else p.sendMessage("§7[Crown] You stand with them.");
        }
        if (!any) p.sendMessage("§a[Crown] No coalitions are forming. The world is not, at present, organising against anybody.");
    }

    private void status(Player p, FactionsHook.FactionInfo target) {
        var d = manager.data();
        p.sendMessage("§6[Crown] " + target.name() + " §7(" + target.governmentId() + ")");
        p.sendMessage("§7 Legitimacy: §f" + (int) manager.legitimacy(target.id()) + " (" + manager.legitimacyBand(target.id()) + ")");
        for (String cause : d.legitimacyCausesOf(target.id(), CrownManager.STATUS_CAUSES)) {
            String[] parts = cause.split("\\|", 4);
            if (parts.length == 4) p.sendMessage("§7   " + parts[1] + " — " + parts[3]);
        }
        p.sendMessage("§7 Prestige: §f" + (int) manager.prestigeOf(target.id())
                + " §7· Infamy: §f" + (int) manager.infamyOf(target.id())
                + " §7· Exhaustion: §f" + (int) manager.exhaustionOf(target.id()));
        SubjectRec bond = d.subjectOf(target.id());
        if (bond != null) p.sendMessage("§7 Subject of §f" + manager.nameOf(bond.overlord) + " §7(" + bond.type + ", liberty " + (int) bond.libertyDesire + ")");
        var pret = d.activePretenderOf(target.id());
        // 1.2.5 parity (full-audit V1): the GUI status item also prints
        // the pretender's foreign funding — the text leg omitted it.
        if (pret != null) p.sendMessage("§c Pretender: " + pret.claimantName + " (strength " + (int) pret.strength
                + ", foreign funding " + (int) pret.fundingTotal + ")");
    }

    private void help(Player p) {
        p.sendMessage("§6[Crown] The grand strategy of Argutus — everything also lives in the /crown GUI.");
        p.sendMessage("§e/crown §7— hub · §e/crown status [faction] §7— legitimacy, prestige, infamy");
        p.sendMessage("§e/crown subjects §7· §e/crown propose <subjugate|protection|union> <faction> … §7· §e/crown proposals §7· §e/crown accept|decline <id>");
        p.sendMessage("§e/crown release|integrate|reassert <subject> §7— the overlord's hand");
        p.sendMessage("§e/crown claims §7· §e/crown fabricate <faction> <world:x:z> §7· §e/crown renounce <id> §7· §e/crown chip <faction>");
        p.sendMessage("§e/crown war §7· §e/crown missions §7· §e/crown occupation §7· §e/crown coalition [join <id>] §7· §e/crown unions [list|info [faction]|assent] §7· §e/crown unite [confirm] §7· §e/crown fund <pretender>");
        p.sendMessage("§e/crown charters §7[list|info <id>|issue <personal|standard|grand|company <id>> [here|x,z]|renew <id>|sell <id> <buyer> <price> (an offer the buyer answers)|offers|accept <offer>|decline <offer>|withdraw <offer>|discoveries <id>|guest <discovery> <player>|unguest <discovery> <player>|release <discovery>|buyclaim <discovery>] §7— the frontier");
        p.sendMessage("§7Nothing here is upkeep. The world moves at the daily cycle; you make the decisions.");
        p.sendMessage("§7Irreversible and treasury commands ask twice: the first run explains, a repeat within 30 seconds confirms (1.2.6).");
    }

    // ------------------------------------------------------------ admin

    private boolean admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("argutuscrown.admin") && sender instanceof Player) {
            sender.sendMessage("§c[Crown] Admin only.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§7[Crown] admin: status | daily | subject <sub> <overlord> <type> | endsubject <faction> | event <faction> <delta> <detail> | infamy <faction> <value> | map | charters | charter void <id>");
            return true;
        }
        switch (args[1].toLowerCase()) {
            case "status" -> {
                var d = manager.data();
                sender.sendMessage("§6[Crown] factions=" + manager.factions().allFactions().size()
                        + " subjects=" + d.subjects.size() + " claims=" + d.claims.size()
                        + " occupations=" + d.occupations.size() + " pretenders=" + d.pretenders.size()
                        + " coalitions=" + d.coalitions.size() + " unions=" + d.unions.size()
                        + " cores=" + d.cores.size() + " lastDaily=" + d.lastDailyDate);
                for (var f : manager.factions().allFactions())
                    sender.sendMessage("§7 " + f.name() + ": legitimacy " + (int) manager.legitimacy(f.id())
                            + " (" + manager.legitimacyBand(f.id()) + "), exhaustion " + (int) manager.exhaustionOf(f.id())
                            + ", infamy " + (int) manager.infamyOf(f.id()) + ", prestige " + (int) manager.prestigeOf(f.id()));
                for (var u : d.unions) {
                    if (!"ACTIVE".equals(u.status)) continue;
                    sender.sendMessage("§7 UNION " + manager.nameOf(u.senior) + " (senior) + " + manager.nameOf(u.junior)
                            + " (junior) under " + u.sovereignName + ": age " + (CrownManager.today() - u.sinceDay)
                            + "d, strain " + (int) u.strain + " (daysAbove " + u.strainDaysAbove + "), assentExpiry "
                            + manager.warAssentExpiry(u.junior) + ", UK " + (manager.unitedKingdomUnlocked(u) ? "UNLOCKED" : "locked"));
                }
            }
            case "daily" -> { boolean ran = manager.runDaily(); sender.sendMessage(ran ? "§a[Crown] Daily cycle run." : "§e[Crown] Daily cycle deferred/failed - day not marked done, it will retry."); }
            case "charters" -> {
                var d = manager.data();
                sender.sendMessage("§6[Crown] Frontier Bounty Fund: " + (int) d.bountyFund
                        + " · charters=" + d.charters.size() + " · discoveries=" + d.discoveries.size()
                        + " · prospects=" + d.prospects.size());
                for (var c : d.charters)
                    sender.sendMessage("§7 " + c.id + " " + c.clazz + " held by " + manager.charters().holderDisplay(c)
                            + " — " + c.world + " " + c.centerCx + "," + c.centerCz + " r" + c.radius
                            + ", " + c.state + ", expires day " + c.expiryDay
                            + ", discoveries " + d.discoveriesOf(c.id).size());
            }
            case "charter" -> {
                if (args.length < 4 || !args[2].equalsIgnoreCase("void")) {
                    sender.sendMessage("§7Usage: /crown admin charter void <id>");
                    return true;
                }
                sender.sendMessage("§e[Crown] " + manager.charters().voidCharter(args[3]));
            }
            case "map" -> { manager.refreshMapModes(); sender.sendMessage("§a[Crown] Map layers refreshed (political territory included)."); }
            case "subject" -> {
                if (args.length < 5) { sender.sendMessage("§7Usage: /crown admin subject <subject> <overlord> <VASSAL|TRIBUTARY|PUPPET>"); return true; }
                var sub = resolveFaction(args[2]); var over = resolveFaction(args[3]);
                if (sub == null || over == null) { sender.sendMessage("§c[Crown] Unknown faction."); return true; }
                sender.sendMessage("§e[Crown] " + manager.adminSubject(sub.id(), over.id(), args[4].toUpperCase(), "ADMIN"));
            }
            case "endsubject" -> {
                if (args.length < 3) { sender.sendMessage("§7Usage: /crown admin endsubject <faction>"); return true; }
                var sub = resolveFaction(args[2]);
                if (sub == null) { sender.sendMessage("§c[Crown] Unknown faction."); return true; }
                sender.sendMessage("§e[Crown] " + manager.adminEndSubject(sub.id()));
            }
            case "event" -> {
                if (args.length < 5) { sender.sendMessage("§7Usage: /crown admin event <faction> <delta> <detail…> — appends a LEGITIMACY LEDGER event (the only way legitimacy moves)"); return true; }
                var target = resolveFaction(args[2]);
                if (target == null) { sender.sendMessage("§c[Crown] Unknown faction."); return true; }
                double delta;
                try { delta = Double.parseDouble(args[3]); } catch (NumberFormatException e) { sender.sendMessage("§c[Crown] Delta must be a number."); return true; }
                String detail = String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length));
                sender.sendMessage("§e[Crown] " + manager.adminLegitimacyEvent(target.id(), delta, detail));
            }
            case "infamy" -> {
                if (args.length < 4) { sender.sendMessage("§7Usage: /crown admin infamy <faction> <value>"); return true; }
                var target = resolveFaction(args[2]);
                if (target == null) { sender.sendMessage("§c[Crown] Unknown faction."); return true; }
                try {
                    manager.data().infamy.put(target.id().toString(), Double.parseDouble(args[3]));
                    manager.save();
                    sender.sendMessage("§a[Crown] Infamy of " + target.name() + " set to " + args[3] + ".");
                } catch (NumberFormatException e) { sender.sendMessage("§c[Crown] Value must be a number."); }
            }
            default -> sender.sendMessage("§7[Crown] admin: status | daily | subject | endsubject | event | infamy | map | charters | charter void <id>");
        }
        return true;
    }

    // ------------------------------------------------------------ tab completion

    private static final List<String> SUBS = List.of("help", "status", "diplomacy", "subjects", "propose", "proposals",
            "accept", "decline", "release", "integrate", "reassert", "claims", "fabricate", "renounce", "chip",
            "war", "missions", "occupation", "coalition", "unions", "unite", "fund", "charters", "admin");

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBS) if (s.startsWith(args[0].toLowerCase())) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase();
        if (args.length == 2) {
            switch (sub) {
                case "status" ->
                        { for (var f : manager.factions().allFactions()) if (f.name().toLowerCase().startsWith(args[1].toLowerCase())) out.add(f.name()); }
                case "release", "integrate", "reassert" -> {
                    // 1.2.5 parity (full-audit V7, the PD-3 class): these
                    // offered EVERY faction name, but the manager accepts
                    // only the caller's own subjects — and per act only
                    // the subset its own refusal rules leave standing
                    // (integration refuses a UNION partner; reassert
                    // refuses a subject that is not REBELLING). Offer
                    // exactly each act's acceptance set, as the GUI does.
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        if (f != null) for (SubjectRec s : manager.data().subjectsOf(f.id())) {
                            if (sub.equals("integrate") && "UNION".equals(s.type)) continue;
                            if (sub.equals("reassert") && !"REBELLING".equals(s.status)) continue;
                            String n = manager.nameOf(s.subject);
                            if (n.toLowerCase().startsWith(args[1].toLowerCase()) && !out.contains(n)) out.add(n);
                        }
                    }
                }
                case "fabricate", "chip" -> {
                    // 1.2.5 parity (full-audit V7): the GUI flow picker
                    // excludes the caller's own faction (and the manager
                    // refuses a self-proposal / self-chip) — don't offer it.
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        for (var other : manager.factions().allFactions()) {
                            if (f != null && other.id().equals(f.id())) continue;
                            if (other.name().toLowerCase().startsWith(args[1].toLowerCase())) out.add(other.name());
                        }
                    }
                }
                case "propose" -> { for (String k : List.of("subjugate", "protection", "union")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                case "accept", "decline" -> {
                    // 1.2.4 parity (PD-3): respondProposal refuses any
                    // proposal not addressed to the responder's faction,
                    // and the GUI registers accept/decline only on
                    // incoming items — offer only the ids this caller
                    // could actually answer.
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        if (f != null) for (var pr : manager.data().proposals)
                            if ("PENDING".equals(pr.status) && pr.toFaction.equals(f.id())
                                    && pr.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(pr.id);
                    }
                }
                case "renounce" -> {
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        if (f != null) for (ClaimRec c : manager.data().claimsOf(f.id()))
                            if (c.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(c.id);
                    }
                }
                case "fund" -> {
                    // 1.2.4 parity (PD-3): fundPretender refuses a
                    // pretender against the funder's OWN faction (and
                    // the GUI never renders that row) — don't offer it.
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        if (f != null) for (var pr : manager.data().pretenders)
                            if ("ACTIVE".equals(pr.status) && !pr.faction.equals(f.id())
                                    && pr.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(pr.id);
                    }
                }
                case "coalition" -> { if ("join".startsWith(args[1].toLowerCase())) out.add("join"); }
                case "unions" -> { for (String k : List.of("list", "info", "assent")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                case "unite" -> { if ("confirm".startsWith(args[1].toLowerCase())) out.add("confirm"); }
                case "charters" -> { for (String k : List.of("list", "info", "issue", "renew", "sell", "offers", "accept", "decline", "withdraw", "discoveries", "guest", "unguest", "release", "buyclaim")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                case "admin" -> { for (String k : List.of("status", "daily", "subject", "endsubject", "event", "infamy", "map", "charters", "charter")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                default -> {}
            }
            return out;
        }
        if (sub.equals("charters") && sender instanceof Player p) {
            var d = manager.data();
            if (args.length == 3) {
                switch (args[1].toLowerCase()) {
                    case "issue" -> { for (String k : List.of("personal", "standard", "grand", "company")) if (k.startsWith(args[2].toLowerCase())) out.add(k); }
                    case "info" -> {
                        // 1.2.3 parity: info is a public read — any charter id
                        // resolves and the GUI lists all charters for exactly
                        // this purpose — so its completion is NOT holder-scoped.
                        for (var c : d.charters) if (c.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(c.id);
                    }
                    case "renew", "discoveries", "sell" -> {
                        for (var c : d.charters) if (manager.charters().holderSide(p, c) && c.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(c.id);
                    }
                    case "accept", "decline" -> {
                        // 1.2.8 (audit NEW-1): offer only the offers
                        // this caller could actually answer — the
                        // PD-3 scoping the proposal completion set.
                        for (var o : manager.charters().offersAwaiting(p))
                            if (o.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(o.id);
                    }
                    case "withdraw" -> {
                        for (var o : manager.charters().offersVisibleTo(p))
                            if ("OPEN".equals(o.status) && p.getUniqueId().toString().equals(o.openerKey)
                                    && o.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(o.id);
                    }
                    case "guest", "unguest", "release", "buyclaim" -> {
                        for (var disc : d.discoveries) {
                            var c = d.charterById(disc.charterId);
                            if (c != null && manager.charters().holderSide(p, c) && disc.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(disc.id);
                        }
                    }
                    default -> {}
                }
                return out;
            }
            if (args.length == 4) {
                switch (args[1].toLowerCase()) {
                    case "sell" -> {
                        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) if (online.getName().toLowerCase().startsWith(args[3].toLowerCase())) out.add(online.getName());
                        for (var fac : manager.factions().allFactions()) if (fac.name().toLowerCase().startsWith(args[3].toLowerCase())) out.add(fac.name());
                    }
                    case "guest", "unguest" -> {
                        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) if (online.getName().toLowerCase().startsWith(args[3].toLowerCase())) out.add(online.getName());
                    }
                    case "issue" -> {
                        if (args[2].equalsIgnoreCase("company")) {
                            // 1.2.2 parity: a company id belongs at this position,
                            // not "here" — offer the ids Crown has licensed before
                            // (its own COMPANY charter records; Crown holds no
                            // Companies registry of its own).
                            for (var c : d.charters)
                                if ("COMPANY".equals(c.holderKind) && !c.holderCompany.isEmpty()
                                        && c.holderCompany.toLowerCase().startsWith(args[3].toLowerCase())
                                        && !out.contains(c.holderCompany)) out.add(c.holderCompany);
                        } else if ("here".startsWith(args[3].toLowerCase())) out.add("here");
                    }
                    default -> {}
                }
                return out;
            }
            if (args.length == 5) {
                // charters issue company <id> [here|x,z] — the centre position.
                if (args[1].equalsIgnoreCase("issue") && args[2].equalsIgnoreCase("company")
                        && "here".startsWith(args[4].toLowerCase())) out.add("here");
                return out;
            }
        }
        if (args.length == 3 && sub.equals("admin") && args[1].equalsIgnoreCase("charter")) {
            if ("void".startsWith(args[2].toLowerCase())) out.add("void");
            return out;
        }
        if (args.length == 4 && sub.equals("admin") && args[1].equalsIgnoreCase("charter")) {
            for (var c : manager.data().charters) if (c.id.toLowerCase().startsWith(args[3].toLowerCase())) out.add(c.id);
            return out;
        }
        if (args.length == 3 && sub.equals("unions") && args[1].equalsIgnoreCase("info"))
            for (var f : manager.factions().allFactions()) if (f.name().toLowerCase().startsWith(args[2].toLowerCase())) out.add(f.name());
        if (args.length == 3 && sub.equals("propose") && sender instanceof Player p) {
            // 1.2.5 parity (full-audit V7): propose refuses a self-proposal
            // in the manager and the GUI target picker excludes the
            // caller's faction — completion no longer offers it either.
            var f = factionOf(p);
            for (var other : manager.factions().allFactions()) {
                if (f != null && other.id().equals(f.id())) continue;
                if (other.name().toLowerCase().startsWith(args[2].toLowerCase())) out.add(other.name());
            }
        }
        if (args.length == 4 && sub.equals("propose") && args[1].equalsIgnoreCase("subjugate") || args.length == 4 && sub.equals("propose") && args[1].equalsIgnoreCase("protection"))
            for (String t : com.argutus.crown.logic.SubjectTypes.ALL) if (t.startsWith(args[3].toUpperCase())) out.add(t);
        if (args.length == 3 && sub.equals("fabricate") && sender instanceof Player p) {
            var target = resolveFaction(args[1]);
            if (target != null) for (String key : target.claims()) if (key.startsWith(args[2])) out.add(key);
        }
        if (args.length == 3 && sub.equals("coalition") && args[1].equalsIgnoreCase("join")) {
            // 1.2.4 parity (PD-3): joinCoalition refuses any coalition
            // the faction was not invited to, and the GUI presents
            // joining only on invited rows — offer only those ids.
            if (sender instanceof Player p) {
                var f = factionOf(p);
                if (f != null) for (var c : manager.data().coalitions)
                    if (!"RESOLVED".equals(c.status) && c.invited.contains(f.id())
                            && c.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(c.id);
            }
        }
        return out;
    }
}
