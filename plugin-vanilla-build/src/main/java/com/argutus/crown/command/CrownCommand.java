package com.argutus.crown.command;

import com.argutus.crown.CrownManager;
import com.argutus.crown.gui.CrownHub;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.ExhaustionMath;
import com.argutus.crown.logic.MissionTrees;
import com.argutus.crown.model.ClaimRec;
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

    public CrownCommand(CrownHub hub, CrownManager manager) {
        this.hub = hub;
        this.manager = manager;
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
                            + (s.arrears > 0 ? ", arrears " + (int) s.arrears : ""));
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
                    if (pr.toFaction.equals(f.id())) { any = true; p.sendMessage("§a[Crown] " + pr.id + " INCOMING " + pr.kind + " from " + manager.nameOf(pr.fromFaction) + " — /crown accept " + pr.id + " · /crown decline " + pr.id); }
                    else if (pr.fromFaction.equals(f.id())) { any = true; p.sendMessage("§7[Crown] " + pr.id + " outgoing " + pr.kind + " to " + manager.nameOf(pr.toFaction)); }
                }
                if (!any) p.sendMessage("§7[Crown] No proposals on any table.");
            }
            case "accept", "decline" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown " + sub + " <proposal id> (see /crown proposals)"); return true; }
                p.sendMessage("§e[Crown] " + manager.respondProposal(f.id(), args[1], sub.equals("accept")));
            }
            case "release", "integrate", "reassert" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown " + sub + " <subject faction>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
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
                p.sendMessage("§7[Crown] Claim chips: " + manager.data().claimChips.getOrDefault(f.id().toString(), 0));
            }
            case "fabricate" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown fabricate <faction> <claim key world:x:z>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                p.sendMessage("§e[Crown] " + manager.fabricate(f.id(), target.id(), args[2]));
            }
            case "renounce" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown renounce <claim id> (see /crown claims)"); return true; }
                p.sendMessage("§e[Crown] " + manager.renounceClaim(f.id(), args[1]));
            }
            case "chip" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown chip <faction>"); return true; }
                var target = resolveFaction(args[1]);
                if (target == null) { p.sendMessage("§c[Crown] No such faction."); return true; }
                p.sendMessage("§e[Crown] " + manager.spendChip(f.id(), target.id()));
            }
            case "war" -> hub.openWar(p);
            case "missions" -> hub.openMissions(p);
            case "occupation" -> hub.openOccupation(p);
            case "coalition" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("join")) {
                    if (!requireLeader(p, f)) return true;
                    if (args.length < 3) { p.sendMessage("§7[Crown] Usage: /crown coalition join <coalition id>"); return true; }
                    p.sendMessage("§e[Crown] " + manager.joinCoalition(f.id(), args[2]));
                } else hub.openCoalition(p);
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
                if (args.length > 1 && args[1].equalsIgnoreCase("confirm"))
                    p.sendMessage("§e[Crown] " + manager.confirmUnitedKingdom(f.id()));
                else
                    p.sendMessage("§e[Crown] " + manager.proposeUnitedKingdom(f.id()));
            }
            case "fund" -> {
                if (!requireLeader(p, f)) return true;
                if (args.length < 2) { p.sendMessage("§7[Crown] Usage: /crown fund <pretender id> (see /crown unions)"); return true; }
                p.sendMessage("§e[Crown] " + manager.fundPretender(f.id(), args[1]));
            }
            default -> help(p);
        }
        return true;
    }

    // ------------------------------------------------------------ §C12 charters (full text parity with the hub page)

    private void charters(Player p, FactionsHook.FactionInfo f, String[] args) {
        var engine = manager.charters();
        var d = manager.data();
        if (args.length < 2) { hub.openCharters(p); return; }
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "list" -> {
                boolean any = false;
                for (var c : d.charters) {
                    if (!engine.holderSide(p, c) && !"ACTIVE".equals(c.state)) continue;
                    if (!engine.holderSide(p, c)) continue;
                    any = true;
                    p.sendMessage("§6[Crown] §f" + c.id + " §7" + c.clazz + " · " + c.world + " " + c.centerCx + "," + c.centerCz
                            + " r" + c.radius + " · " + c.state + " · until day " + c.expiryDay
                            + " · " + d.discoveriesOf(c.id).size() + " discoveries");
                }
                if (!any) p.sendMessage("§7[Crown] You hold no charters. /crown charters issue <personal|standard|grand> [here|x,z]");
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
                        + " §7· Prospects: §f" + d.prospects.stream().filter(l -> l.startsWith(c.id + "|")).count());
                if (engine.holderSide(p, c))
                    for (var disc : d.discoveriesOf(c.id))
                        p.sendMessage("§7  " + disc.id + " " + disc.typeId + " at " + disc.ax + "," + disc.ay + "," + disc.az
                                + (disc.major ? " (MAJOR)" : " (minor)") + ", day " + disc.day
                                + ", guests " + disc.guests.size() + (disc.pacified ? ", PACIFIED" : ""));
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
                p.sendMessage("§e[Crown] " + engine.renew(p, args[2]));
            }
            case "sell" -> {
                if (args.length < 5) { p.sendMessage("§7[Crown] Usage: /crown charters sell <id> <player|faction> <price>"); return; }
                double price;
                try { price = Double.parseDouble(args[4]); } catch (NumberFormatException e) { p.sendMessage("§c[Crown] Price must be a number."); return; }
                Player buyer = org.bukkit.Bukkit.getPlayerExact(args[3]);
                if (buyer != null) { p.sendMessage("§e[Crown] " + engine.sellToPlayer(p, args[2], buyer, price)); return; }
                var bf = resolveFaction(args[3]);
                if (bf == null) { p.sendMessage("§c[Crown] No such player or faction."); return; }
                p.sendMessage("§e[Crown] " + engine.sellToFaction(p, args[2], bf.id(), price));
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
                            + (disc.pacified ? " · PACIFIED" : "") + " · guests: " + disc.guests.size());
                for (String pr : d.prospects) if (pr.startsWith(c.id + "|")) {
                    String[] parts = pr.split("\\|", 4);
                    if (parts.length == 4) p.sendMessage("§7[Crown] Prospect: §f" + parts[2] + " §7near " + parts[3] + " (day " + parts[1] + ", approximate)");
                }
            }
            case "guest", "unguest" -> {
                if (args.length < 4) { p.sendMessage("§7[Crown] Usage: /crown charters " + sub + " <discovery id> <player>"); return; }
                Player guest = org.bukkit.Bukkit.getPlayerExact(args[3]);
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
                p.sendMessage("§e[Crown] " + engine.buyClaim(p, args[2]));
            }
            default -> p.sendMessage("§7[Crown] charters: list | info <id> | issue <class> [here|x,z] | renew <id> | sell <id> <buyer> <price> | discoveries <id> | guest <discovery> <player> | unguest <discovery> <player> | release <discovery> | buyclaim <discovery>");
        }
    }

    private void status(Player p, FactionsHook.FactionInfo target) {
        var d = manager.data();
        p.sendMessage("§6[Crown] " + target.name() + " §7(" + target.governmentId() + ")");
        p.sendMessage("§7 Legitimacy: §f" + (int) manager.legitimacy(target.id()) + " (" + manager.legitimacyBand(target.id()) + ")");
        for (String cause : d.legitimacyCausesOf(target.id(), 5)) {
            String[] parts = cause.split("\\|", 4);
            if (parts.length == 4) p.sendMessage("§7   " + parts[1] + " — " + parts[3]);
        }
        p.sendMessage("§7 Prestige: §f" + (int) manager.prestigeOf(target.id())
                + " §7· Infamy: §f" + (int) manager.infamyOf(target.id())
                + " §7· Exhaustion: §f" + (int) manager.exhaustionOf(target.id()));
        SubjectRec bond = d.subjectOf(target.id());
        if (bond != null) p.sendMessage("§7 Subject of §f" + manager.nameOf(bond.overlord) + " §7(" + bond.type + ", liberty " + (int) bond.libertyDesire + ")");
        var pret = d.activePretenderOf(target.id());
        if (pret != null) p.sendMessage("§c Pretender: " + pret.claimantName + " (strength " + (int) pret.strength + ")");
    }

    private void help(Player p) {
        p.sendMessage("§6[Crown] The grand strategy of Argutus — everything also lives in the /crown GUI.");
        p.sendMessage("§e/crown §7— hub · §e/crown status [faction] §7— legitimacy, prestige, infamy");
        p.sendMessage("§e/crown subjects §7· §e/crown propose <subjugate|protection|union> <faction> … §7· §e/crown proposals §7· §e/crown accept|decline <id>");
        p.sendMessage("§e/crown release|integrate|reassert <subject> §7— the overlord's hand");
        p.sendMessage("§e/crown claims §7· §e/crown fabricate <faction> <world:x:z> §7· §e/crown renounce <id> §7· §e/crown chip <faction>");
        p.sendMessage("§e/crown war §7· §e/crown missions §7· §e/crown occupation §7· §e/crown coalition [join <id>] §7· §e/crown unions [list|info [faction]|assent] §7· §e/crown unite [confirm] §7· §e/crown fund <pretender>");
        p.sendMessage("§e/crown charters §7[list|info <id>|issue <personal|standard|grand|company <id>> [here|x,z]|renew <id>|sell <id> <buyer> <price>|discoveries <id>|guest <discovery> <player>|release <discovery>|buyclaim <discovery>] §7— the frontier");
        p.sendMessage("§7Nothing here is upkeep. The world moves at the daily cycle; you make the decisions.");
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
                case "status", "release", "integrate", "reassert", "fabricate", "chip" ->
                        { for (var f : manager.factions().allFactions()) if (f.name().toLowerCase().startsWith(args[1].toLowerCase())) out.add(f.name()); }
                case "propose" -> { for (String k : List.of("subjugate", "protection", "union")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                case "accept", "decline" -> {
                    for (var pr : manager.data().proposals)
                        if ("PENDING".equals(pr.status) && pr.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(pr.id);
                }
                case "renounce" -> {
                    if (sender instanceof Player p) {
                        var f = factionOf(p);
                        if (f != null) for (ClaimRec c : manager.data().claimsOf(f.id()))
                            if (c.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(c.id);
                    }
                }
                case "fund" -> {
                    for (var pr : manager.data().pretenders)
                        if ("ACTIVE".equals(pr.status) && pr.id.toLowerCase().startsWith(args[1].toLowerCase())) out.add(pr.id);
                }
                case "coalition" -> { if ("join".startsWith(args[1].toLowerCase())) out.add("join"); }
                case "unions" -> { for (String k : List.of("list", "info", "assent")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
                case "unite" -> { if ("confirm".startsWith(args[1].toLowerCase())) out.add("confirm"); }
                case "charters" -> { for (String k : List.of("list", "info", "issue", "renew", "sell", "discoveries", "guest", "unguest", "release", "buyclaim")) if (k.startsWith(args[1].toLowerCase())) out.add(k); }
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
                    case "info", "renew", "discoveries", "sell" -> {
                        for (var c : d.charters) if (manager.charters().holderSide(p, c) && c.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(c.id);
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
                    case "issue" -> { if ("here".startsWith(args[3].toLowerCase())) out.add("here"); }
                    default -> {}
                }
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
        if (args.length == 3 && sub.equals("propose"))
            for (var f : manager.factions().allFactions()) if (f.name().toLowerCase().startsWith(args[2].toLowerCase())) out.add(f.name());
        if (args.length == 4 && sub.equals("propose") && args[1].equalsIgnoreCase("subjugate") || args.length == 4 && sub.equals("propose") && args[1].equalsIgnoreCase("protection"))
            for (String t : List.of("VASSAL", "TRIBUTARY", "PUPPET")) if (t.startsWith(args[3].toUpperCase())) out.add(t);
        if (args.length == 3 && sub.equals("fabricate") && sender instanceof Player p) {
            var target = resolveFaction(args[1]);
            if (target != null) for (String key : target.claims()) if (key.startsWith(args[2])) out.add(key);
        }
        if (args.length == 3 && sub.equals("coalition") && args[1].equalsIgnoreCase("join"))
            for (var c : manager.data().coalitions)
                if (!"RESOLVED".equals(c.status) && c.id.toLowerCase().startsWith(args[2].toLowerCase())) out.add(c.id);
        return out;
    }
}
