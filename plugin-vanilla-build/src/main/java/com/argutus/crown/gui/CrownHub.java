package com.argutus.crown.gui;

import com.argutus.crown.CrownManager;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.ExhaustionMath;
import com.argutus.crown.logic.MissionTrees;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.CoalitionRec;
import com.argutus.crown.model.OccupationRec;
import com.argutus.crown.model.PretenderRec;
import com.argutus.crown.model.ProposalRec;
import com.argutus.crown.model.SubjectRec;
import com.argutus.crown.model.UnionRec;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /crown GUI hub (INTERFACE LAW: the GUI is the primary surface; the
 * /crown text command carries full parity). Panels: Status, Diplomacy
 * (subjects, proposals), Claims (fabrication, chips), War (exhaustion,
 * both sides — the enemy as an honest band), Missions, Occupation (ONE
 * settling number per claim, nothing else — §C8), Coalition, Unions.
 * §C0: no panel asks the player to maintain anything; buttons are
 * diplomacy and decisions only.
 */
public final class CrownHub implements Listener {
    private static final String T = "§8Argutus Crown";
    private final CrownManager manager;

    private final Map<UUID, String> viewOf = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> slotActions = new HashMap<>();
    private final Map<UUID, String> flowMode = new HashMap<>();     // SUBJUGATE | PROTECTION | UNION | FABRICATE | CHIP
    private final Map<UUID, UUID> flowTarget = new HashMap<>();     // chosen faction in a flow
    private final Map<UUID, UUID> unionTarget = new HashMap<>();    // awaiting sovereign name for this target
    private final Map<UUID, String> sellAwait = new HashMap<>();    // §C12: awaiting a sell price in chat: "charterId|PLAYER|name" / "charterId|FACTION|uuid"
    private final Map<UUID, Boolean> companyAwait = new HashMap<>(); // §C12: awaiting a company id in chat for a licensed charter

    public CrownHub(CrownManager manager) { this.manager = manager; }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) { meta.setDisplayName(name); if (lore.length > 0) meta.setLore(List.of(lore)); it.setItemMeta(meta); }
        return it;
    }

    private static Inventory inv(String title, int size) { return Bukkit.createInventory(null, size, T + " · " + title); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    private void begin(Player p, String view, Inventory inv) {
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
        inv.setItem(inv.getSize() - 5, item(Material.ARROW, "§e← Back"));
        slotActions.get(p.getUniqueId()).put(inv.getSize() - 5, "nav:HUB");
    }

    private void act(Player p, Inventory inv, int slot, ItemStack it, String action) {
        inv.setItem(slot, it);
        slotActions.get(p.getUniqueId()).put(slot, action);
    }

    // ------------------------------------------------------------ hub

    public void openHub(Player p) {
        var f = factionOf(p);
        Inventory inv = inv("Crown", 27);
        viewOf.put(p.getUniqueId(), "HUB");
        slotActions.put(p.getUniqueId(), new HashMap<>());
        if (f == null) {
            inv.setItem(13, item(Material.BARRIER, "§cYou are not in a faction",
                    "§7Crown is the game of factions. Join or found one first."));
            p.openInventory(inv);
            return;
        }
        var d = manager.data();
        SubjectRec myBond = d.subjectOf(f.id());
        act(p, inv, 4, item(Material.GOLDEN_HELMET, "§6" + f.name(),
                "§7Legitimacy: §f" + (int) manager.legitimacy(f.id()) + " (" + manager.legitimacyBand(f.id()) + ")",
                "§7Prestige: §f" + (int) manager.prestigeOf(f.id()),
                myBond != null ? "§7Answers to: §f" + manager.nameOf(myBond.overlord) + " (" + myBond.type.toLowerCase() + ")" : "§7Sovereign — answers to nobody",
                "§7Subjects: §f" + d.subjectsOf(f.id()).size()), "nav:STATUS");
        act(p, inv, 10, item(Material.IRON_SWORD, "§eDiplomacy", "§7Subjects, proposals, protection"), "nav:DIPLOMACY");
        act(p, inv, 12, item(Material.FILLED_MAP, "§eClaims", "§7Pressed claims, fabrication, chips",
                "§7You press §f" + d.claimsOf(f.id()).size() + " §7claims"), "nav:CLAIMS");
        act(p, inv, 14, item(Material.SHIELD, "§eWar", "§7Exhaustion — yours exact, theirs a band"), "nav:WAR");
        act(p, inv, 16, item(Material.BOOK, "§eMissions", "§7Short trees. Reward-only. Optional."), "nav:MISSIONS");
        act(p, inv, 19, item(Material.CHAINMAIL_CHESTPLATE, "§eOccupation", "§7Settling %, one number per claim"), "nav:OCCUPATION");
        act(p, inv, 20, item(Material.COMPASS, "§eCharters", "§7The frontier: charters, discoveries, rights",
                "§7Fund: §f" + (int) d.bountyFund + " §7(fee-fed)"), "nav:CHARTERS");
        act(p, inv, 21, item(Material.BELL, "§eCoalitions", "§7Who is organising against whom"), "nav:COALITION");
        act(p, inv, 23, item(Material.GOLDEN_APPLE, "§eUnions", "§7Personal unions & the United Kingdom"), "nav:UNIONS");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ status

    public void openStatus(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Status", 54);
        begin(p, "STATUS", inv);
        var d = manager.data();
        inv.setItem(4, item(Material.GOLDEN_HELMET, "§6" + f.name() + " — " + f.governmentId(),
                "§7Legitimacy: §f" + (int) manager.legitimacy(f.id()) + " (" + manager.legitimacyBand(f.id()) + ")",
                "§7War exhaustion: §f" + (int) manager.exhaustionOf(f.id()),
                "§7Infamy: §f" + (int) manager.infamyOf(f.id()),
                "§7Prestige: §f" + (int) manager.prestigeOf(f.id()),
                "§7Claim chips: §f" + d.claimChips.getOrDefault(f.id().toString(), 0)));
        int slot = 9;
        inv.setItem(slot++, item(Material.PAPER, "§eRecent causes of legitimacy"));
        for (String cause : d.legitimacyCausesOf(f.id(), 12)) {
            String[] parts = cause.split("\\|", 4);
            if (parts.length < 4) continue;
            inv.setItem(slot++, item(Material.PAPER, "§f" + parts[3],
                    "§7" + parts[2] + " · " + parts[1] + " · day " + parts[0]));
            if (slot >= 44) break;
        }
        PretenderRec pret = d.activePretenderOf(f.id());
        if (pret != null)
            inv.setItem(45, item(Material.WITHER_SKELETON_SKULL, "§cPretender: " + pret.claimantName,
                    "§7Strength: §f" + (int) pret.strength, "§7Foreign funding: §f" + (int) pret.fundingTotal,
                    "§7Legitimacy is the cure."));
        SubjectRec bond = d.subjectOf(f.id());
        if (bond != null && "UNION".equals(bond.type))
            inv.setItem(46, item(Material.GOLDEN_APPLE, "§6Personal union under " + manager.nameOf(bond.overlord),
                    "§7Bond: §fPERSONAL UNION — no tribute, mutual defence automatic",
                    "§7Your government, constitution and people remain your own."));
        else if (bond != null)
            inv.setItem(46, item(Material.LEAD, "§eYou answer to " + manager.nameOf(bond.overlord),
                    "§7Bond: §f" + bond.type, "§7Liberty desire: §f" + (int) bond.libertyDesire,
                    "§7Tribute: §f" + (int) bond.tributeDaily + "/day"));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ diplomacy

    public void openDiplomacy(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Diplomacy", 54);
        begin(p, "DIPLOMACY", inv);
        var d = manager.data();
        boolean leader = manager.isLeader(f, p.getUniqueId());
        int slot = 0;
        for (SubjectRec s : d.subjectsOf(f.id())) {
            if (slot >= 27) break;
            if ("UNION".equals(s.type)) {
                // §C11: union partners are shown DISTINCTLY — a shared crown, not a yoke.
                act(p, inv, slot++, item(Material.GOLDEN_APPLE, "§6" + manager.nameOf(s.subject) + " — PERSONAL UNION partner",
                        "§7Two kingdoms, one crown. No tribute. Mutual defence automatic.",
                        "§7It keeps its own government, constitution and people.",
                        "§7Status: §f" + s.status), "subject:" + s.subject);
                continue;
            }
            act(p, inv, slot++, item(Material.IRON_BARS, "§e" + manager.nameOf(s.subject) + " — your " + s.type.toLowerCase(),
                    "§7Status: §f" + s.status, "§7Liberty desire: §f" + (int) s.libertyDesire,
                    "§7Tribute: §f" + (int) s.tributeDaily + "/day" + (s.arrears > 0 ? " §c(arrears " + (int) s.arrears + ")" : ""),
                    s.integrationStartDay >= 0 ? "§aIntegration under way" : "§7Click to manage"), "subject:" + s.subject);
        }
        SubjectRec bond = d.subjectOf(f.id());
        if (bond != null && "UNION".equals(bond.type))
            inv.setItem(27, item(Material.GOLDEN_APPLE, "§6Your crown is in PERSONAL UNION under " + manager.nameOf(bond.overlord),
                    "§7No tribute. Mutual defence automatic. Your government,",
                    "§7constitution and people remain your own.",
                    "§7Status: §f" + bond.status));
        else if (bond != null)
            inv.setItem(27, item(Material.LEAD, "§eYour bond: " + bond.type.toLowerCase() + " of " + manager.nameOf(bond.overlord),
                    "§7Liberty desire: §f" + (int) bond.libertyDesire, "§7Status: §f" + bond.status));
        slot = 28;
        for (ProposalRec pr : d.proposals) {
            if (!"PENDING".equals(pr.status)) continue;
            boolean incoming = pr.toFaction.equals(f.id());
            boolean outgoing = pr.fromFaction.equals(f.id());
            if (!incoming && !outgoing) continue;
            if (slot >= 45) break;
            act(p, inv, slot++, item(Material.WRITABLE_BOOK,
                    (incoming ? "§aIncoming: " : "§7Outgoing: ") + pr.kind + " — " + manager.nameOf(incoming ? pr.fromFaction : pr.toFaction),
                    "§7" + (incoming ? "Click to accept · shift-click to decline" : "Awaiting their answer"),
                    pr.kind.equals("UNION") ? "§7Sovereign: §f" + pr.sovereignName : "§7As: §f" + pr.subjectType,
                    "§7Expires day " + pr.expiresDay), "proposal:" + pr.id + ":" + (incoming ? "in" : "out"));
        }
        if (leader) {
            act(p, inv, 45, item(Material.IRON_SWORD, "§ePropose subjugation…", "§7Choose a faction to kneel"), "flow:SUBJUGATE");
            act(p, inv, 46, item(Material.SHIELD, "§eSeek protection…", "§7Ask a stronger crown to take you in"), "flow:PROTECTION");
            act(p, inv, 47, item(Material.GOLDEN_APPLE, "§ePropose personal union…", "§7Two crowns, one sovereign"), "flow:UNION");
        } else {
            inv.setItem(45, item(Material.PAPER, "§7Diplomacy is the leader's hand to play."));
        }
        p.openInventory(inv);
    }

    public void openSubject(Player p, UUID subjectId) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        SubjectRec s = manager.data().subjectOf(subjectId);
        if (s == null || !s.overlord.equals(f.id())) { openDiplomacy(p); return; }
        Inventory inv = inv("Subject", 27);
        begin(p, "SUBJECT", inv);
        if ("UNION".equals(s.type)) {
            // §C11: a union partner is not managed like a subject — no release, no integration, no tribute ledger.
            inv.setItem(4, item(Material.GOLDEN_APPLE, "§6" + manager.nameOf(s.subject) + " — PERSONAL UNION partner",
                    "§7Status: §f" + s.status,
                    "§7No tribute, no liberty ledger, no absorption.",
                    "§7The bond is the shared sovereign; it is governed",
                    "§7from the Unions panel (strain, assent, United Kingdom)."));
            p.openInventory(inv);
            return;
        }
        inv.setItem(4, item(Material.IRON_BARS, "§e" + manager.nameOf(s.subject) + " — " + s.type.toLowerCase(),
                "§7Status: §f" + s.status, "§7Liberty desire: §f" + (int) s.libertyDesire,
                "§7Tribute: §f" + (int) s.tributeDaily + "/day", "§7Arrears: §f" + (int) s.arrears));
        if (manager.isLeader(f, p.getUniqueId())) {
            act(p, inv, 10, item(Material.OAK_DOOR, "§aRelease them", "§7Freedom, freely given. Prestige follows."), "do:release:" + s.subject);
            act(p, inv, 12, item(Material.ANVIL, "§eBegin integration", "§7A long, loyal absorption"), "do:integrate:" + s.subject);
            if ("REBELLING".equals(s.status))
                act(p, inv, 14, item(Material.IRON_AXE, "§cRe-assert rule", "§7Put the rising down — at a price"), "do:reassert:" + s.subject);
        }
        p.openInventory(inv);
    }

    public void openTargets(Player p, String mode) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        flowMode.put(p.getUniqueId(), mode);
        Inventory inv = inv("Choose a faction", 54);
        begin(p, "TARGETS", inv);
        int slot = 0;
        for (var other : manager.factions().allFactions()) {
            if (other.id().equals(f.id())) continue;
            if (slot >= 45) break;
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + other.name(),
                    "§7" + other.governmentId() + " · " + other.claimCount() + " claims · " + other.memberCount() + " members"),
                    "target:" + other.id());
        }
        p.openInventory(inv);
    }

    public void openTypes(Player p, UUID target) {
        Inventory inv = inv("Choose the bond", 27);
        begin(p, "TYPES", inv);
        flowTarget.put(p.getUniqueId(), target);
        act(p, inv, 11, item(Material.IRON_SWORD, "§eVassal", "§7Fights beside you, pays steady tribute"), "type:VASSAL");
        act(p, inv, 13, item(Material.GOLD_INGOT, "§eTributary", "§7Pays more, fights only in defence"), "type:TRIBUTARY");
        act(p, inv, 15, item(Material.IRON_BARS, "§ePuppet", "§7Pays least, held tightest"), "type:PUPPET");
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ claims

    public void openClaims(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Claims", 54);
        begin(p, "CLAIMS", inv);
        var d = manager.data();
        int slot = 0;
        for (ClaimRec c : d.claimsOf(f.id())) {
            if (slot >= 36) break;
            act(p, inv, slot++, item(Material.FILLED_MAP, "§eClaim on " + manager.nameOf(c.targetFaction),
                    "§7Chunk: §f" + c.claimKey, "§7Kind: §f" + c.kind,
                    "§7Held since day " + c.createdDay, "§cClick, then Renounce below — or just click to renounce"),
                    "claim:" + c.id);
        }
        slot = 36;
        for (var fab : d.fabrications) {
            if (!fab.faction.equals(f.id())) continue;
            if (slot >= 45) break;
            inv.setItem(slot++, item(Material.INK_SAC, "§7Forging a claim on " + manager.nameOf(fab.targetFaction),
                    "§7Completes day " + fab.completesDay));
        }
        if (manager.isLeader(f, p.getUniqueId())) {
            act(p, inv, 45, item(Material.INK_SAC, "§eFabricate a claim…", "§7A faction project — your clerks, not your hands"), "flow:FABRICATE");
            act(p, inv, 46, item(Material.EMERALD, "§eSpend a claim chip (" + d.claimChips.getOrDefault(f.id().toString(), 0) + ")",
                    "§7Press a claim on a faction's heartland"), "flow:CHIP");
        }
        p.openInventory(inv);
    }

    public void openClaimPick(Player p, UUID targetFaction) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        var target = manager.factions().byId(targetFaction);
        if (target == null) { openClaims(p); return; }
        flowTarget.put(p.getUniqueId(), targetFaction);
        Inventory inv = inv("Pick their claim", 54);
        begin(p, "CLAIMPICK", inv);
        int slot = 0;
        for (String key : target.claims()) {
            if (slot >= 45) break;
            act(p, inv, slot++, item(Material.MAP, "§e" + key, "§7Held by " + target.name()), "fab:" + key);
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ war

    public void openWar(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("War", 54);
        begin(p, "WAR", inv);
        double high = manager.plugin().getConfig().getDouble("exhaustion.band-high", 50);
        double extreme = manager.plugin().getConfig().getDouble("exhaustion.band-extreme", 80);
        int slot = 0;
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
            // §C3: espionage narrows the fog when NPCs reports a width; otherwise the config default rules (1.0.0 behaviour).
            double fog = manager.enemyFogWidth(f.id(), enemy);
            double[] band = ExhaustionMath.foggedBand(theirs, fog);
            inv.setItem(slot++, item(Material.IRON_SWORD, "§eWar with " + manager.nameOf(enemy),
                    "§7Your exhaustion: §f" + (int) mine + " (" + ExhaustionMath.band(mine, high, extreme) + ")",
                    "§7Their exhaustion: §f~" + (int) band[0] + "–" + (int) band[1] + " (estimate — spies would narrow it)",
                    "§7Score: §f" + (int) w.scoreFor(f.id()) + " — " + (int) w.scoreFor(enemy),
                    mine >= extreme ? "§cPEACE PRESSURE: CRITICAL — your people are near breaking." :
                    mine >= high ? "§ePeace pressure is rising at home." : "§7Your people endure."));
            if (slot >= 45) break;
        }
        if (!any) inv.setItem(4, item(Material.WHITE_BANNER, "§aYour faction is at peace",
                "§7Exhaustion: §f" + (int) manager.exhaustionOf(f.id()) + " (recovering)"));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ missions

    public void openMissions(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        manager.evaluateMissions(f, CrownManager.today());
        Inventory inv = inv("Missions", 54);
        begin(p, "MISSIONS", inv);
        var d = manager.data();
        String treeId = d.missionTreeOf(f.id());
        MissionTrees.Tree tree = null;
        for (var t : MissionTrees.allTrees()) if (t.id().equalsIgnoreCase(treeId)) tree = t;
        if (tree == null) { inv.setItem(4, item(Material.BOOK, "§7No tree assigned yet.")); p.openInventory(inv); return; }
        inv.setItem(4, item(Material.BOOK, "§6" + tree.name(),
                "§7Optional. Reward-only. Nothing here gates anything."));
        List<String> done = d.missionDoneOf(f.id());
        int slot = 9;
        boolean frontier = true;
        for (MissionTrees.Node node : tree.nodes()) {
            boolean isDone = done.contains(node.id());
            Material m = isDone ? Material.EMERALD : (frontier ? Material.WRITABLE_BOOK : Material.GRAY_DYE);
            inv.setItem(slot++, item(m, (isDone ? "§a✔ " : frontier ? "§e▶ " : "§7· ") + node.name(),
                    "§7Goal: §f" + node.condition() + " ≥ " + (int) node.target(),
                    "§7Reward: §f" + node.rewardText()));
            if (!isDone) frontier = false;
            if (slot >= 45) break;
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ occupation

    public void openOccupation(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Occupation", 54);
        begin(p, "OCCUPATION", inv);
        var d = manager.data();
        double garrisonBase = manager.plugin().getConfig().getDouble("occupation.garrison-base", 2.0);
        int slot = 0;
        double bill = 0;
        for (OccupationRec o : d.occupations) {
            if (!o.holder.equals(f.id())) continue;
            double g = com.argutus.crown.logic.OccupationMath.garrisonRequired(o.settling, o.foreignness, garrisonBase);
            bill += g;
            if (slot < 36) inv.setItem(slot++, item(Material.CHAINMAIL_CHESTPLATE, "§e" + o.claimKey,
                    "§7Settling: §f" + (int) o.settling + "%",
                    "§7Garrison need: §f" + String.format("%.1f", g) + " soldiers (the Director posts them)",
                    "§7Taken from: §f" + manager.nameOf(o.previousOwner)));
        }
        inv.setItem(45, item(Material.PAPER, "§eTotal garrison bill: §f" + String.format("%.1f", bill) + " soldiers",
                "§7Unsettled land yields less and grows nothing.",
                "§7It settles on its own — cores, kin and temples speed it. Nothing here needs you."));
        slot = 36;
        for (OccupationRec o : d.occupations) {
            if (o.previousOwner == null || !o.previousOwner.equals(f.id()) || o.holder.equals(f.id())) continue;
            if (slot >= 44) break;
            inv.setItem(slot++, item(Material.BARRIER, "§cYour land under " + manager.nameOf(o.holder),
                    "§7" + o.claimKey + " — settling " + (int) o.settling + "% into their rule"));
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ coalition

    public void openCoalition(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Coalitions", 54);
        begin(p, "COALITION", inv);
        var d = manager.data();
        int slot = 0;
        for (CoalitionRec c : d.coalitions) {
            if ("RESOLVED".equals(c.status)) continue;
            boolean mine = c.target.equals(f.id());
            boolean member = c.members.contains(f.id());
            boolean invited = c.invited.contains(f.id());
            if (!mine && !member && !invited) continue;
            if (slot >= 45) break;
            List<String> names = new ArrayList<>();
            for (UUID m : c.members) names.add(manager.nameOf(m));
            act(p, inv, slot++, item(Material.BELL, (mine ? "§cAgainst YOU: " : "§eCoalition against ") + manager.nameOf(c.target),
                    "§7Status: §f" + c.status,
                    "§7Members: §f" + (names.isEmpty() ? "none yet" : String.join(", ", names)),
                    invited ? "§aClick to join the stance" : mine ? "§7Infamy " + (int) manager.infamyOf(f.id())
                            + " — let it cool below the line and this dissolves." : "§7You stand with them."),
                    "coalition:" + c.id);
        }
        if (slot == 0) inv.setItem(4, item(Material.WHITE_BANNER, "§aNo coalitions are forming",
                "§7The world is not, at present, organising against anybody."));
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ unions

    public void openUnions(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Unions", 54);
        begin(p, "UNIONS", inv);
        var d = manager.data();
        UnionRec u = d.unionInvolving(f.id());
        if (u == null) {
            inv.setItem(4, item(Material.PAPER, "§7Your crown stands alone",
                    "§7A personal union forms when one sovereign stands first",
                    "§7in the lines of two factions. Propose one in Diplomacy."));
        } else {
            boolean senior = u.senior.equals(f.id());
            UUID other = senior ? u.junior : u.senior;
            long assentExp = manager.warAssentExpiry(u.junior);
            inv.setItem(4, item(Material.GOLDEN_APPLE, "§6Personal union with " + manager.nameOf(other),
                    "§7Sovereign: §f" + u.sovereignName,
                    "§7You are the " + (senior ? "SENIOR" : "JUNIOR") + " partner",
                    "§7Union age: §f" + (CrownManager.today() - u.sinceDay) + " days · strain " + (int) u.strain,
                    "§7No tribute · mutual defence automatic · separate wars need the sovereign's assent",
                    "§7War assent: §f" + (assentExp >= 0 ? "GRANTED until day " + assentExp : "not granted"),
                    "§7United Kingdom: §f" + (manager.unitedKingdomUnlocked(u) ? "UNLOCKED" : "not yet — a generation, with legitimacy in both crowns")));
            if (manager.isLeader(f, p.getUniqueId())) {
                if (senior) {
                    act(p, inv, 45, item(Material.GOLDEN_HELMET, "§6Propose the UNITED KINGDOM",
                            "§7The only peaceful full merge in the world"), "do:unite-propose");
                    act(p, inv, 46, item(Material.IRON_SWORD, "§eGrant war assent",
                            "§7Let your junior partner wage a separate war",
                            "§7with the union's blessing"), "do:unite-assent");
                } else act(p, inv, 45, item(Material.GOLDEN_HELMET, "§6Confirm the UNITED KINGDOM",
                        "§7If the senior partner has proposed it"), "do:unite-confirm");
            }
        }
        // Pretenders elsewhere — fundable foreign policy
        int slot = 9;
        for (PretenderRec pr : d.pretenders) {
            if (!"ACTIVE".equals(pr.status) || pr.faction.equals(f.id())) continue;
            if (slot >= 44) break;
            act(p, inv, slot++, item(Material.WITHER_SKELETON_SKULL, "§e" + pr.claimantName + " vs " + manager.nameOf(pr.faction),
                    "§7Claim strength: §f" + (int) pr.strength,
                    "§7Funded so far: §f" + (int) pr.fundingTotal,
                    "§7Click to fund one step from your treasury"), "fund:" + pr.id);
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ charters (§C12.11 — full parity with /crown charters)

    public void openCharters(Player p) {
        Inventory inv = inv("Charters", 54);
        begin(p, "CHARTERS", inv);
        var d = manager.data();
        var engine = manager.charters();
        int slot = 0;
        for (var c : d.charters) {
            if (!engine.holderSide(p, c)) continue;
            if (slot >= 36) break;
            act(p, inv, slot++, item(Material.COMPASS, "§6" + c.id + " — " + c.clazz + " charter",
                    "§7Holder: §f" + engine.holderDisplay(c),
                    "§7Region: §f" + c.world + " " + c.centerCx + "," + c.centerCz + " (radius " + c.radius + ")",
                    "§7State: §f" + c.state + " §7· until day " + c.expiryDay,
                    "§7Discoveries: §f" + d.discoveriesOf(c.id).size(),
                    "§7Click for detail, renew, discoveries, sale"), "charter:" + c.id);
        }
        if (slot == 0) inv.setItem(4, item(Material.PAPER, "§7You hold no charters",
                "§7Buy one below and walk it. A charter is bought",
                "§7once and ridden — no upkeep, ever."));
        inv.setItem(36, item(Material.PAPER, "§eFrontier Bounty Fund: §f" + (int) d.bountyFund,
                "§7Fed ONLY by charter fees. It pays discovery and",
                "§7threat bounties — and nothing when it is empty."));
        var personal = engine.classSpec("PERSONAL");
        var standard = engine.classSpec("STANDARD");
        var grand = engine.classSpec("GRAND");
        act(p, inv, 45, item(Material.LEATHER_BOOTS, "§eIssue PERSONAL charter (here)",
                "§7Fee " + (int) personal.fee() + " · radius " + personal.radiusChunks() + " · " + personal.days() + " days",
                "§7The loner game. One active per player."), "charter-issue:PERSONAL");
        act(p, inv, 46, item(Material.FILLED_MAP, "§eIssue STANDARD charter (here)",
                "§7Fee " + (int) standard.fee() + " · radius " + standard.radiusChunks() + " · " + standard.days() + " days",
                "§7Faction treasury pays; leader issues."), "charter-issue:STANDARD");
        act(p, inv, 47, item(Material.END_CRYSTAL, "§eIssue GRAND charter (here)",
                "§7Fee " + (int) grand.fee() + " · radius " + grand.radiusChunks() + " · " + grand.days() + " days",
                "§7EXCLUSIVE: blocks rival attribution in its ground."), "charter-issue:GRAND");
        act(p, inv, 48, item(Material.EMERALD, "§eIssue COMPANY charter (here)…",
                "§7Under license: your home faction's leader countersigns",
                "§7when the region touches claims; Crown licenses",
                "§7claim-free frontier directly."), "charter-issue:COMPANY");
        p.openInventory(inv);
    }

    public void openCharterDetail(Player p, String charterId) {
        var d = manager.data();
        var c = d.charterById(charterId);
        if (c == null) { openCharters(p); return; }
        var engine = manager.charters();
        Inventory inv = inv("Charter " + c.id, 27);
        begin(p, "CHARTER", inv);
        inv.setItem(4, item(Material.COMPASS, "§6" + c.id + " — " + c.clazz + " charter",
                "§7Holder: §f" + engine.holderDisplay(c),
                "§7Region: §f" + c.world + " " + c.centerCx + "," + c.centerCz + " (radius " + c.radius + ")",
                "§7State: §f" + c.state + " §7· issued day " + c.issuedDay + " · until day " + c.expiryDay,
                "§7Rights while live: claim discount · exploitation · first refusal"));
        if (engine.holderSide(p, c)) {
            act(p, inv, 10, item(Material.CLOCK, "§eRenew", "§7Fresh term at the renewal factor;",
                    "§7discoveries ride on, triumph not re-counted"), "charter-renew:" + c.id);
            act(p, inv, 12, item(Material.BOOK, "§eDiscoveries", "§7What this charter has found —",
                    "§7locations shown only to the holder"), "charter-discoveries:" + c.id);
            act(p, inv, 14, item(Material.EMERALD, "§eSell…", "§7Holder + remaining term transfer;",
                    "§7recorded discoveries stay credited to their finders"), "charter-sell:" + c.id);
        }
        p.openInventory(inv);
    }

    public void openCharterDiscoveries(Player p, String charterId) {
        var d = manager.data();
        var c = d.charterById(charterId);
        if (c == null) { openCharters(p); return; }
        Inventory inv = inv("Discoveries — " + c.id, 54);
        begin(p, "DISCOVERIES", inv);
        int slot = 0;
        for (var disc : d.discoveriesOf(c.id)) {
            if (slot >= 36) break;
            act(p, inv, slot++, item(disc.major ? Material.END_CRYSTAL : Material.PAPER,
                    "§e" + disc.typeId.replace('_', ' ') + " §7(" + disc.id + ")",
                    "§7At §f" + disc.world + " " + disc.ax + "," + disc.ay + "," + disc.az,
                    "§7Found day " + disc.day + " by " + org.bukkit.Bukkit.getOfflinePlayer(disc.discoverer).getName(),
                    disc.major ? "§7MAJOR — rights attach" : "§7Minor — loot window only",
                    disc.pacified ? "§aPACIFIED" : "§7Not pacified",
                    "§7Guests named: §f" + disc.guests.size() + " §7(click to manage)"), "discovery:" + disc.id);
        }
        if (slot == 0) inv.setItem(4, item(Material.PAPER, "§7Nothing found yet", "§7Walk the region. The frontier speaks to charter holders."));
        slot = 36;
        for (String pr : d.prospects) {
            if (!pr.startsWith(c.id + "|")) continue;
            String[] parts = pr.split("\\|", 4);
            if (parts.length == 4 && slot < 45)
                inv.setItem(slot++, item(Material.SPYGLASS, "§eProspect: " + parts[2],
                        "§7Near §f" + parts[3] + " §7(day " + parts[1] + ")", "§7Approximate — counts, not veins. No rights ride on it."));
        }
        p.openInventory(inv);
    }

    public void openDiscoveryDetail(Player p, String discoveryId) {
        var d = manager.data();
        var disc = d.discoveryById(discoveryId);
        if (disc == null) { openCharters(p); return; }
        var engine = manager.charters();
        Inventory inv = inv("Discovery " + disc.id, 27);
        begin(p, "DISCOVERY", inv);
        inv.setItem(4, item(Material.COMPASS, "§e" + disc.typeId.replace('_', ' ') + " §7(" + disc.id + ")",
                "§7At §f" + disc.world + " " + disc.ax + "," + disc.ay + "," + disc.az,
                "§7Charter: §f" + disc.charterId + " §7· found day " + disc.day,
                "§7First refusal, buyout and release ride the text twin:",
                "§7/crown charters release|buyclaim " + disc.id));
        int slot = 9;
        for (String g : disc.guests) {
            if (slot >= 17) break;
            var off = org.bukkit.Bukkit.getOfflinePlayer(java.util.UUID.fromString(g));
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§eGuest: " + off.getName(),
                    "§7Named by hand for THIS structure (R19).", "§cClick to unname"), "charter-unguest:" + disc.id + ":" + g);
        }
        act(p, inv, 18, item(Material.WRITABLE_BOOK, "§eName a guest…",
                "§7Pick an online player. Per structure, by hand —",
                "§7alliances never auto-extend (R19)."), "charter-guestpick:" + disc.id);
        p.openInventory(inv);
    }

    public void openCharterSellPicker(Player p, String charterId) {
        Inventory inv = inv("Sell " + charterId + " to…", 54);
        begin(p, "SELLPICK", inv);
        int slot = 0;
        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (online.equals(p) || slot >= 27) continue;
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + online.getName(),
                    "§7Sell to this player — you will type the price in chat"), "charter-sellto:" + charterId + ":PLAYER:" + online.getName());
        }
        for (var fac : manager.factions().allFactions()) {
            if (slot >= 45) break;
            act(p, inv, slot++, item(Material.WHITE_BANNER, "§e" + fac.name(),
                    "§7Sell to this faction — you will type the price in chat"), "charter-sellto:" + charterId + ":FACTION:" + fac.id());
        }
        p.openInventory(inv);
    }

    public void openGuestPicker(Player p, String discoveryId) {
        Inventory inv = inv("Name a guest at " + discoveryId, 54);
        begin(p, "GUESTPICK", inv);
        int slot = 0;
        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + online.getName(),
                    "§7Name this player a guest at the structure"), "charter-guest:" + discoveryId + ":" + online.getName());
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ chat capture (union sovereign)

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        boolean sell = sellAwait.containsKey(p.getUniqueId());
        boolean company = companyAwait.containsKey(p.getUniqueId());
        if (!sell && !company && !unionTarget.containsKey(p.getUniqueId())) return;
        e.setCancelled(true);
        String msg = e.getMessage().trim();
        if (sell) {
            String spec = sellAwait.remove(p.getUniqueId());
            Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                if (msg.equalsIgnoreCase("cancel")) { p.sendMessage("§7[Crown] Sale cancelled."); return; }
                double price;
                try { price = Double.parseDouble(msg); }
                catch (NumberFormatException ex) { p.sendMessage("§c[Crown] That was not a price — sale cancelled."); return; }
                String[] parts = spec.split("\\|", 3);
                if (parts[1].equals("PLAYER")) {
                    Player buyer = Bukkit.getPlayerExact(parts[2]);
                    if (buyer == null) { p.sendMessage("§c[Crown] That buyer is no longer online."); return; }
                    p.sendMessage("§e[Crown] " + manager.charters().sellToPlayer(p, parts[0], buyer, price));
                } else {
                    p.sendMessage("§e[Crown] " + manager.charters().sellToFaction(p, parts[0], UUID.fromString(parts[2]), price));
                }
            });
            return;
        }
        if (company) {
            companyAwait.remove(p.getUniqueId());
            Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                if (msg.equalsIgnoreCase("cancel")) { p.sendMessage("§7[Crown] Company charter cancelled."); return; }
                p.sendMessage("§e[Crown] " + manager.charters().issueCompany(p, msg,
                        p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4));
            });
            return;
        }
        UUID target = unionTarget.remove(p.getUniqueId());
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (msg.equalsIgnoreCase("cancel")) { p.sendMessage("§7[Crown] Union proposal cancelled."); return; }
            var f = factionOf(p);
            if (f == null) return;
            p.sendMessage("§e[Crown] " + manager.propose(f.id(), target, "UNION", "VASSAL", msg, false));
        });
    }

    // ------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();
        if (!title.startsWith(T)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null) return;
        Map<Integer, String> actions = slotActions.get(p.getUniqueId());
        if (actions == null) return;
        String action = actions.get(e.getSlot());
        if (action == null) return;
        var f = factionOf(p);
        String[] parts = action.split(":", 3);
        switch (parts[0]) {
            case "nav" -> {
                switch (parts[1]) {
                    case "HUB" -> openHub(p);
                    case "STATUS" -> openStatus(p);
                    case "DIPLOMACY" -> openDiplomacy(p);
                    case "CLAIMS" -> openClaims(p);
                    case "WAR" -> openWar(p);
                    case "MISSIONS" -> openMissions(p);
                    case "OCCUPATION" -> openOccupation(p);
                    case "COALITION" -> openCoalition(p);
                    case "UNIONS" -> openUnions(p);
                    case "CHARTERS" -> openCharters(p);
                    default -> openHub(p);
                }
            }
            case "charter" -> openCharterDetail(p, parts[1]);
            case "charter-issue" -> {
                switch (parts[1]) {
                    case "PERSONAL" -> p.sendMessage("§e[Crown] " + manager.charters().issuePersonal(p,
                            p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4));
                    case "STANDARD", "GRAND" -> p.sendMessage("§e[Crown] " + manager.charters().issueFaction(p, parts[1],
                            p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4));
                    case "COMPANY" -> {
                        companyAwait.put(p.getUniqueId(), Boolean.TRUE);
                        p.closeInventory();
                        p.sendMessage("§e[Crown] Name the company the license is for (type it in chat, or 'cancel'):");
                    }
                    default -> { }
                }
                if (!"COMPANY".equals(parts[1])) openCharters(p);
            }
            case "charter-renew" -> {
                p.sendMessage("§e[Crown] " + manager.charters().renew(p, parts[1]));
                openCharterDetail(p, parts[1]);
            }
            case "charter-discoveries" -> openCharterDiscoveries(p, parts[1]);
            case "discovery" -> openDiscoveryDetail(p, parts[1]);
            case "charter-sell" -> openCharterSellPicker(p, parts[1]);
            case "charter-sellto" -> {
                // parts[1] = charter id, parts[2] = "PLAYER:name" or "FACTION:uuid"
                String[] rest = parts[2].split(":", 2);
                sellAwait.put(p.getUniqueId(), parts[1] + "|" + rest[0] + "|" + rest[1]);
                p.closeInventory();
                p.sendMessage("§e[Crown] Type the sale price in chat (or 'cancel'):");
            }
            case "charter-guestpick" -> openGuestPicker(p, parts[1]);
            case "charter-guest" -> {
                Player guest = org.bukkit.Bukkit.getPlayerExact(parts[2]);
                if (guest != null) p.sendMessage("§e[Crown] " + manager.charters().addGuest(p, parts[1], guest));
                openDiscoveryDetail(p, parts[1]);
            }
            case "charter-unguest" -> {
                Player guest = org.bukkit.Bukkit.getPlayer(java.util.UUID.fromString(parts[2]));
                if (guest != null) p.sendMessage("§e[Crown] " + manager.charters().removeGuest(p, parts[1], guest));
                openDiscoveryDetail(p, parts[1]);
            }
            case "subject" -> openSubject(p, UUID.fromString(parts[1]));
            case "proposal" -> {
                if (f == null) return;
                if (parts.length >= 3 && parts[2].equals("in")) {
                    boolean accept = !e.isShiftClick();
                    p.sendMessage("§e[Crown] " + manager.respondProposal(f.id(), parts[1], accept));
                }
                openDiplomacy(p);
            }
            case "flow" -> {
                switch (parts[1]) {
                    case "SUBJUGATE" -> openTargets(p, "SUBJUGATE");
                    case "PROTECTION" -> openTargets(p, "PROTECTION");
                    case "UNION" -> openTargets(p, "UNION");
                    case "FABRICATE" -> openTargets(p, "FABRICATE");
                    case "CHIP" -> openTargets(p, "CHIP");
                    default -> openHub(p);
                }
            }
            case "target" -> {
                if (f == null) return;
                UUID target = UUID.fromString(parts[1]);
                String mode = flowMode.getOrDefault(p.getUniqueId(), "SUBJUGATE");
                switch (mode) {
                    case "SUBJUGATE" -> openTypes(p, target);
                    case "PROTECTION" -> openTypes(p, target);
                    case "UNION" -> {
                        unionTarget.put(p.getUniqueId(), target);
                        p.closeInventory();
                        p.sendMessage("§e[Crown] Name the sovereign who wears both crowns (type it in chat, or 'cancel'):");
                    }
                    case "FABRICATE" -> openClaimPick(p, target);
                    case "CHIP" -> {
                        p.sendMessage("§e[Crown] " + manager.spendChip(f.id(), target));
                        openClaims(p);
                    }
                    default -> openHub(p);
                }
            }
            case "type" -> {
                if (f == null) return;
                UUID target = flowTarget.get(p.getUniqueId());
                if (target == null) { openDiplomacy(p); return; }
                String mode = flowMode.getOrDefault(p.getUniqueId(), "SUBJUGATE");
                String kind = mode.equals("PROTECTION") ? "PROTECTION" : "SUBJUGATION";
                p.sendMessage("§e[Crown] " + manager.propose(f.id(), target, kind, parts[1], "", false));
                openDiplomacy(p);
            }
            case "fab" -> {
                if (f == null) return;
                UUID target = flowTarget.get(p.getUniqueId());
                if (target == null) { openClaims(p); return; }
                p.sendMessage("§e[Crown] " + manager.fabricate(f.id(), target, parts[1]));
                openClaims(p);
            }
            case "claim" -> {
                if (f == null) return;
                p.sendMessage("§e[Crown] " + manager.renounceClaim(f.id(), parts[1]));
                openClaims(p);
            }
            case "coalition" -> {
                if (f == null) return;
                p.sendMessage("§e[Crown] " + manager.joinCoalition(f.id(), parts[1]));
                openCoalition(p);
            }
            case "fund" -> {
                if (f == null) return;
                p.sendMessage("§e[Crown] " + manager.fundPretender(f.id(), parts[1]));
                openUnions(p);
            }
            case "do" -> {
                if (f == null) return;
                switch (parts[1]) {
                    case "release" -> p.sendMessage("§e[Crown] " + manager.releaseSubject(f.id(), UUID.fromString(parts[2])));
                    case "integrate" -> p.sendMessage("§e[Crown] " + manager.startIntegration(f.id(), UUID.fromString(parts[2])));
                    case "reassert" -> p.sendMessage("§e[Crown] " + manager.reassert(f.id(), UUID.fromString(parts[2])));
                    case "unite-propose" -> p.sendMessage("§e[Crown] " + manager.proposeUnitedKingdom(f.id()));
                    case "unite-confirm" -> p.sendMessage("§e[Crown] " + manager.confirmUnitedKingdom(f.id()));
                    case "unite-assent" -> {
                        var u2 = manager.data().unionInvolving(f.id());
                        if (u2 != null) p.sendMessage("§e[Crown] " + manager.grantWarAssent(f.id(), u2.junior));
                    }
                    default -> { return; }
                }
                openDiplomacy(p);
            }
            default -> { /* unknown action: ignore */ }
        }
    }
}
