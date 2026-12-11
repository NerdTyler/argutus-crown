package com.argutus.crown.gui;

import com.argutus.crown.CrownManager;
import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.ChatCapture;
import com.argutus.crown.logic.ConfirmGate;
import com.argutus.crown.logic.ExhaustionMath;
import com.argutus.crown.logic.HubLayout;
import com.argutus.crown.logic.MissionTrees;
import com.argutus.crown.logic.PageMath;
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
import org.bukkit.event.player.PlayerQuitEvent;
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
    // 1.2.8 (shipped-code audit NEW-5): the four chat captures (union
    // sovereign name, charter sell price, company id, issue centre)
    // ride ONE armed-state map on the shared ChatCapture discipline —
    // timestamped, five-minute life, cleared on quit. They were plain
    // maps with no expiry and no quit handler anywhere in the plugin:
    // a capture armed and abandoned consumed the player's next chat
    // message whenever it came, even after a relog. Kinds: UNION
    // (payload: target faction uuid), SELL (payload: "charterId|
    // PLAYER|name" / "charterId|FACTION|uuid"), COMPANY, CENTRE.
    private final Map<UUID, ChatCapture.Armed> captures = new HashMap<>();
    private final Map<UUID, String> centrePref = new HashMap<>();    // §C12 (1.2.2 parity): chosen issue centre "cx,cz"; absent = here
    // 1.2.4 parity (PD-C1…PD-C7): per-player page state for the hub's
    // paginated panels + the panel-context ids a page turn re-opens with.
    private final Map<UUID, Map<String, Integer>> pageOf = new HashMap<>();
    private final Map<UUID, String> guestPickOf = new HashMap<>();   // discovery id the guest picker is naming for
    private final Map<UUID, String> sellPickOf = new HashMap<>();    // charter id the sell picker is selling
    private final Map<UUID, String> discoveriesOf = new HashMap<>(); // charter id the discoveries panel is showing
    private final Map<UUID, String> discoveryOf = new HashMap<>();   // discovery id the detail panel is showing
    // 1.2.6 GUI-flow fix (audit S10): the panel the Back arrow returns
    // to — the PARENT panel, not always the hub. Recorded by begin().
    private final Map<UUID, String> backOf = new HashMap<>();
    // 1.2.6 GUI-flow fix (audit S1/L2/L3): the confirm screen's state —
    // the action CONFIRM will execute and the panel Cancel returns to.
    // The ConfirmGate decides execution; these maps only route clicks.
    private final Map<UUID, String> confirmOf = new HashMap<>();
    private final Map<UUID, String> confirmBackOf = new HashMap<>();
    private final ConfirmGate confirmGate = new ConfirmGate();
    private static final long CONFIRM_WINDOW_MS = 300_000L; // a confirm screen lives five minutes, then it has expired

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
        begin(p, view, inv, "nav:HUB");
    }

    /**
     * Open a panel. The Back arrow sits at {@link HubLayout#backSlot}
     * on every panel and returns to {@code backAction} — the parent
     * panel the player walked in from (1.2.6, audit S10: Back used to
     * dump every panel, however deep, at the hub).
     */
    private void begin(Player p, String view, Inventory inv, String backAction) {
        viewOf.put(p.getUniqueId(), view);
        slotActions.put(p.getUniqueId(), new HashMap<>());
        backOf.put(p.getUniqueId(), backAction);
        int back = HubLayout.backSlot(inv.getSize());
        inv.setItem(back, item(Material.ARROW, "§e← Back"));
        slotActions.get(p.getUniqueId()).put(back, "back");
    }

    // ------------------------------------------------------------ the confirm screen (1.2.6, audit S1/L2/L3)

    /**
     * The house confirm pattern, as a screen. Every irreversible the
     * flow audit named routes through here: the first click ASKS (this
     * method opens the screen and returns true — the caller does
     * nothing else); the screen's CONFIRM button re-dispatches the
     * same action, this method's grant check passes, and the caller
     * executes. Cancel and the Back arrow return to
     * {@code returnAction} having changed nothing. A screen left open
     * past {@link #CONFIRM_WINDOW_MS} confirms nothing.
     */
    private boolean askConfirm(Player p, String action, String returnAction, String title, String... lines) {
        String key = p.getUniqueId() + "|" + action;
        if (confirmGate.takeGrant(key)) return false; // this dispatch IS the confirmed execution
        confirmGate.ask(key, System.currentTimeMillis());
        confirmOf.put(p.getUniqueId(), action);
        confirmBackOf.put(p.getUniqueId(), returnAction);
        Inventory inv = inv("Confirm", 27);
        begin(p, "CONFIRM", inv, "confirmstop");
        inv.setItem(4, item(Material.PAPER, "§e" + title, lines));
        act(p, inv, HubLayout.CONFIRM_YES_SLOT, item(Material.EMERALD_BLOCK, "§aCONFIRM",
                "§7Do it. This second click is the point —", "§7nothing irreversible rides on one click any more."), "confirmgo");
        act(p, inv, HubLayout.CONFIRM_NO_SLOT, item(Material.REDSTONE_BLOCK, "§cCancel",
                "§7Change nothing and go back."), "confirmstop");
        p.openInventory(inv);
        return true;
    }

    private void act(Player p, Inventory inv, int slot, ItemStack it, String action) {
        inv.setItem(slot, it);
        slotActions.get(p.getUniqueId()).put(slot, action);
    }

    // ------------------------------------------------------------ paging (1.2.4, PD-C1…PD-C7)

    private int page(Player p, String key) {
        return pageOf.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(key, 0);
    }

    private void setPage(Player p, String key, int pg) {
        pageOf.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, pg);
    }

    /** Fresh entry into a panel restarts its lists at page one (page turns and in-panel actions keep the page). */
    private void resetPages(Player p, String... keys) {
        for (String k : keys) setPage(p, k, 0);
    }

    /** The current page's slice of {@code all}; the stored page is clamped against the live collection first. */
    private <T> List<T> slice(Player p, String key, List<T> all, int perPage) {
        int pg = PageMath.clampPage(page(p, key), all.size(), perPage);
        setPage(p, key, pg);
        return all.subList(PageMath.from(pg, perPage), PageMath.to(pg, perPage, all.size()));
    }

    /** Prev / indicator / Next furniture; renders nothing when the collection fits on one page. */
    private void pager(Player p, Inventory inv, String key, int total, int perPage, int prevSlot, int indSlot, int nextSlot) {
        int pages = PageMath.pageCount(total, perPage);
        if (pages <= 1) return;
        int pg = PageMath.clampPage(page(p, key), total, perPage);
        if (pg > 0) act(p, inv, prevSlot, item(Material.ARROW, "§e← Previous page"), "page:" + key + ":-1");
        inv.setItem(indSlot, item(Material.PAPER, "§7Page §f" + (pg + 1) + " §7of §f" + pages,
                "§7Nothing is hidden — the /crown text twin lists all " + total));
        if (pg < pages - 1) act(p, inv, nextSlot, item(Material.ARROW, "§eNext page →"), "page:" + key + ":1");
    }

    // ------------------------------------------------------------ hub

    public void openHub(Player p) {
        var f = factionOf(p);
        Inventory inv = inv("Crown", 27);
        viewOf.put(p.getUniqueId(), "HUB");
        slotActions.put(p.getUniqueId(), new HashMap<>());
        if (f == null) {
            inv.setItem(13, item(Material.BARRIER, "§cYou are not in a faction",
                    "§7Crown is the game of factions. Join or found one first.",
                    "§7Charters, though, are open to the factionless —"));
            // 1.2.2 parity: PERSONAL charters are the loner game; the hub
            // must not dead-end the exact audience they exist for.
            act(p, inv, 20, item(Material.COMPASS, "§eCharters", "§7The frontier: charters, discoveries, rights",
                    "§7Personal charters need no faction — the loner game",
                    "§7Fund: §f" + (int) manager.data().bountyFund + " §7(fee-fed)"), "nav:CHARTERS");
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
        openStatus(p, factionOf(p));
    }

    /**
     * Status for ANY faction (1.2.2 parity: the text leg's
     * /crown status <faction> had no GUI twin — the panel only ever
     * rendered the viewer's own crown). Same reads as the text leg;
     * the cause list uses the shared CrownManager.STATUS_CAUSES limit.
     */
    public void openStatus(Player p, FactionsHook.FactionInfo target) {
        var f = factionOf(p);
        if (f == null || target == null) { openHub(p); return; }
        boolean own = target.id().equals(f.id());
        Inventory inv = inv("Status", 54);
        begin(p, "STATUS", inv);
        var d = manager.data();
        List<String> header = new ArrayList<>(List.of(
                "§7Legitimacy: §f" + (int) manager.legitimacy(target.id()) + " (" + manager.legitimacyBand(target.id()) + ")",
                "§7War exhaustion: §f" + (int) manager.exhaustionOf(target.id()),
                "§7Infamy: §f" + (int) manager.infamyOf(target.id()),
                "§7Prestige: §f" + (int) manager.prestigeOf(target.id())));
        if (own) header.add("§7Claim chips: §f" + d.claimChips.getOrDefault(target.id().toString(), 0));
        inv.setItem(4, item(Material.GOLDEN_HELMET, "§6" + target.name() + " — " + target.governmentId(),
                header.toArray(new String[0])));
        int slot = 9;
        inv.setItem(slot++, item(Material.PAPER, "§eRecent causes of legitimacy"));
        for (String cause : d.legitimacyCausesOf(target.id(), CrownManager.STATUS_CAUSES)) {
            String[] parts = cause.split("\\|", 4);
            if (parts.length < 4) continue;
            inv.setItem(slot++, item(Material.PAPER, "§f" + parts[3],
                    "§7" + parts[2] + " · " + parts[1] + " · day " + parts[0]));
            if (slot >= 44) break;
        }
        PretenderRec pret = d.activePretenderOf(target.id());
        if (pret != null)
            inv.setItem(45, item(Material.WITHER_SKELETON_SKULL, "§cPretender: " + pret.claimantName,
                    "§7Strength: §f" + (int) pret.strength, "§7Foreign funding: §f" + (int) pret.fundingTotal,
                    "§7Legitimacy is the cure."));
        SubjectRec bond = d.subjectOf(target.id());
        if (bond != null && "UNION".equals(bond.type))
            inv.setItem(46, item(Material.GOLDEN_APPLE, "§6Personal union under " + manager.nameOf(bond.overlord),
                    "§7Bond: §fPERSONAL UNION — no tribute, mutual defence automatic",
                    own ? "§7Your government, constitution and people remain your own."
                        : "§7Their government, constitution and people remain their own."));
        else if (bond != null)
            inv.setItem(46, item(Material.LEAD, "§e" + (own ? "You answer to " : target.name() + " answers to ") + manager.nameOf(bond.overlord),
                    "§7Bond: §f" + bond.type, "§7Liberty desire: §f" + (int) bond.libertyDesire,
                    "§7Tribute: §f" + (int) bond.tributeDaily + "/day"));
        act(p, inv, 47, item(Material.PLAYER_HEAD, "§eView another crown…",
                "§7Any faction's standing — the text leg's /crown status <faction>"), "nav:STATUSPICK");
        p.openInventory(inv);
    }

    /** Faction picker behind Status → "View another crown…" (1.2.2). */
    public void openStatusPicker(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Choose a crown", 54);
        begin(p, "STATUSPICK", inv, "nav:STATUS");
        var all = manager.factions().allFactions();
        int slot = 0;
        for (var other : slice(p, "STATUSPICK", all, 42)) {
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + other.name(),
                    "§7" + other.governmentId() + " · legitimacy §f" + (int) manager.legitimacy(other.id())
                            + " (" + manager.legitimacyBand(other.id()) + ")",
                    other.id().equals(f.id()) ? "§7Your own crown" : "§7Click for their standing"),
                    "statusof:" + other.id());
        }
        pager(p, inv, "STATUSPICK", all.size(), 42, 45, 46, 47);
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
        var subjects = d.subjectsOf(f.id());
        int slot = 0;
        for (SubjectRec s : slice(p, "DIPLOMACY_SUBJ", subjects, 24)) {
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
        pager(p, inv, "DIPLOMACY_SUBJ", subjects.size(), 24, 24, 25, 26);
        List<ProposalRec> props = new ArrayList<>();
        for (ProposalRec pr : d.proposals) {
            if (!"PENDING".equals(pr.status)) continue;
            if (pr.toFaction.equals(f.id()) || pr.fromFaction.equals(f.id())) props.add(pr);
        }
        slot = 28;
        for (ProposalRec pr : slice(p, "DIPLOMACY_PROP", props, 14)) {
            boolean incoming = pr.toFaction.equals(f.id());
            String name = (incoming ? "§aIncoming: " : "§7Outgoing: ") + pr.kind + " — " + manager.nameOf(incoming ? pr.fromFaction : pr.toFaction);
            String terms = pr.kind.equals("UNION") ? "§7Sovereign: §f" + pr.sovereignName : "§7As: §f" + pr.subjectType;
            if (!incoming) {
                // 1.2.6 GUI-flow fix (audit S11): an outgoing row is a
                // display, not a button — plain setItem, like the War
                // and Missions rows, instead of an action that only
                // re-renders.
                inv.setItem(slot++, item(Material.WRITABLE_BOOK, name,
                        "§7Awaiting their answer", terms, "§7Expires day " + pr.expiresDay));
                continue;
            }
            // 1.2.6 GUI-flow fix (audit S9): the accept/decline promise
            // is printed only for the leader who can keep it — a
            // member's row says whose hand answers, as the rest of
            // the plugin's role signposting does.
            act(p, inv, slot++, item(Material.WRITABLE_BOOK, name,
                    leader ? "§7Click to accept (a confirm follows) · shift-click to decline"
                           : "§7Your leader answers proposals",
                    terms, "§7Expires day " + pr.expiresDay), "proposal:" + pr.id + ":in");
        }
        pager(p, inv, "DIPLOMACY_PROP", props.size(), 14, 42, 43, 44);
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
        begin(p, "SUBJECT", inv, "nav:DIPLOMACY");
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
            act(p, inv, 10, item(Material.OAK_DOOR, "§aRelease them", "§7Freedom, freely given. Prestige follows.", "§eClick: a confirm follows"), "do:release:" + s.subject);
            act(p, inv, 12, item(Material.ANVIL, "§eBegin integration", "§7A long, loyal absorption", "§eClick: a confirm follows"), "do:integrate:" + s.subject);
            if ("REBELLING".equals(s.status))
                act(p, inv, 14, item(Material.IRON_AXE, "§cRe-assert rule", "§7Put the rising down — at a price", "§eClick: a confirm follows"), "do:reassert:" + s.subject);
        }
        p.openInventory(inv);
    }

    public void openTargets(Player p, String mode) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        flowMode.put(p.getUniqueId(), mode);
        // 1.2.6 GUI-flow fix (audit L3): the picker names its flow.
        // One identical "Choose a faction" panel served five flows,
        // and in CHIP mode the click SPENT while in the other four it
        // merely chose — the panel now says which flow it is, what a
        // click does in it, and (CHIP) that a confirm stands between
        // the pick and the spend.
        String title = switch (mode) {
            case "PROTECTION" -> "Choose a faction — seek protection";
            case "UNION" -> "Choose a faction — personal union";
            case "FABRICATE" -> "Choose a faction — fabricate a claim";
            case "CHIP" -> "Choose a faction — spend a claim chip";
            default -> "Choose a faction — subjugate";
        };
        Inventory inv = inv(title, 54);
        begin(p, "TARGETS", inv, (mode.equals("FABRICATE") || mode.equals("CHIP")) ? "nav:CLAIMS" : "nav:DIPLOMACY");
        List<FactionsHook.FactionInfo> others = new ArrayList<>();
        for (var other : manager.factions().allFactions()) if (!other.id().equals(f.id())) others.add(other);
        int slot = 0;
        for (var other : slice(p, "TARGETS", others, 42)) {
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + other.name(),
                    "§7" + other.governmentId() + " · " + other.claimCount() + " claims · " + other.memberCount() + " members",
                    mode.equals("CHIP") ? "§eClick to choose — a confirm follows; the chip spends there, not here"
                                        : "§7Click to choose"),
                    "target:" + other.id());
        }
        pager(p, inv, "TARGETS", others.size(), 42, 45, 46, 47);
        if (mode.equals("CHIP"))
            inv.setItem(48, item(Material.EMERALD, "§eClaim chips: §f" + manager.data().claimChips.getOrDefault(f.id().toString(), 0),
                    "§7Picking a faction asks you to confirm before",
                    "§7one chip is spent pressing its heartland claim."));
        p.openInventory(inv);
    }

    public void openTypes(Player p, UUID target) {
        // 1.2.6 GUI-flow fix (audit S6): the panel echoes the chosen
        // faction in its title, and in PROTECTION mode the bond lores
        // speak in the SEEKER's voice — you are the one who would
        // pay and be held, not the overlord reading his own menu.
        String mode = flowMode.getOrDefault(p.getUniqueId(), "SUBJUGATE");
        String tname = manager.nameOf(target);
        Inventory inv = inv("Choose the bond — " + tname, 27);
        begin(p, "TYPES", inv, "flow:" + mode);
        flowTarget.put(p.getUniqueId(), target);
        if (mode.equals("PROTECTION")) {
            act(p, inv, 11, item(Material.IRON_SWORD, "§eVassal", "§7You fight beside " + tname + ", and pay steady tribute"), "type:VASSAL");
            act(p, inv, 13, item(Material.GOLD_INGOT, "§eTributary", "§7You pay more; " + tname + " fights only in your defence"), "type:TRIBUTARY");
            act(p, inv, 15, item(Material.IRON_BARS, "§ePuppet", "§7You pay least, and " + tname + " holds you tightest"), "type:PUPPET");
        } else {
            act(p, inv, 11, item(Material.IRON_SWORD, "§eVassal", "§7Fights beside you, pays steady tribute"), "type:VASSAL");
            act(p, inv, 13, item(Material.GOLD_INGOT, "§eTributary", "§7Pays more, fights only in defence"), "type:TRIBUTARY");
            act(p, inv, 15, item(Material.IRON_BARS, "§ePuppet", "§7Pays least, held tightest"), "type:PUPPET");
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ claims

    public void openClaims(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Claims", 54);
        begin(p, "CLAIMS", inv);
        var d = manager.data();
        var claims = d.claimsOf(f.id());
        int slot = 0;
        for (ClaimRec c : slice(p, "CLAIMS", claims, 33)) {
            // 1.2.6 GUI-flow fix (audit L2): a row click OPENS the
            // claim — it no longer IS the renounce. Renouncing lives
            // on the detail panel, behind the confirm screen.
            act(p, inv, slot++, item(Material.FILLED_MAP, "§eClaim on " + manager.nameOf(c.targetFaction),
                    "§7Chunk: §f" + c.claimKey, "§7Kind: §f" + c.kind,
                    "§7Held since day " + c.createdDay, "§eClick to view — renouncing asks first"),
                    "claimview:" + c.id);
        }
        pager(p, inv, "CLAIMS", claims.size(), 33, 33, 34, 35);
        List<com.argutus.crown.model.FabricationRec> fabs = new ArrayList<>();
        for (var fab : d.fabrications) if (fab.faction.equals(f.id())) fabs.add(fab);
        // 1.2.6 GUI-flow fix (audit S7): the Claims panel explains its
        // empty state like every other panel does.
        if (claims.isEmpty() && fabs.isEmpty())
            inv.setItem(4, item(Material.PAPER, "§7You press no claims",
                    "§7History, holy ground, missions and forgery provide them.",
                    "§7A leader's clerks can forge one — Fabricate, below."));
        slot = 36;
        for (var fab : slice(p, "FABS", fabs, 9)) {
            inv.setItem(slot++, item(Material.INK_SAC, "§7Forging a claim on " + manager.nameOf(fab.targetFaction),
                    "§7Completes day " + fab.completesDay));
        }
        pager(p, inv, "FABS", fabs.size(), 9, 50, 51, 52);
        if (manager.isLeader(f, p.getUniqueId())) {
            // 1.2.7 tail fix (re-audit NEW-1): the fabrication fee is
            // printed where the flow starts — it was stated nowhere
            // on this path while the pick spent it on one click.
            act(p, inv, 45, item(Material.INK_SAC, "§eFabricate a claim…",
                    "§7A faction project — your clerks, not your hands",
                    "§7Costs §f" + (int) manager.fabricationCost() + " §7from the faction treasury (paid to the target realm)",
                    "§eClick: choose a faction — a confirm follows"), "flow:FABRICATE");
            act(p, inv, 46, item(Material.EMERALD, "§eSpend a claim chip (" + d.claimChips.getOrDefault(f.id().toString(), 0) + ")",
                    "§7Press a claim on a faction's heartland"), "flow:CHIP");
        }
        p.openInventory(inv);
    }

    /**
     * One claim, in detail (1.2.6 GUI-flow fix, audit L2). Every other
     * list in this plugin opens a detail view on click; claims were
     * the exception — the row executed the renounce. The renounce now
     * lives here, leader-only, behind the confirm screen.
     */
    public void openClaimDetail(Player p, String claimId) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        ClaimRec c = null;
        for (ClaimRec x : manager.data().claims) if (x.id.equals(claimId)) { c = x; break; }
        if (c == null || !c.holder.equals(f.id())) { openClaims(p); return; }
        Inventory inv = inv("Claim on " + manager.nameOf(c.targetFaction), 27);
        begin(p, "CLAIM", inv, "nav:CLAIMS");
        inv.setItem(4, item(Material.FILLED_MAP, "§eClaim on " + manager.nameOf(c.targetFaction),
                "§7Chunk: §f" + c.claimKey, "§7Kind: §f" + c.kind,
                "§7Held since day " + c.createdDay, "§7Last renewed day " + c.lastRenewedDay,
                "§7A pressing casus belli and reduced occupation friction there."));
        if (manager.isLeader(f, p.getUniqueId()))
            act(p, inv, 13, item(Material.BARRIER, "§cRenounce this claim",
                    "§7Give the claim up for good — the CB and the",
                    "§7occupation relief on that ground end with it.",
                    "§eClick: a confirm follows"), "claimrenounce:" + c.id);
        else
            inv.setItem(13, item(Material.PAPER, "§7Renouncing is the leader's hand only."));
        p.openInventory(inv);
    }

    public void openClaimPick(Player p, UUID targetFaction) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        var target = manager.factions().byId(targetFaction);
        if (target == null) { openClaims(p); return; }
        flowTarget.put(p.getUniqueId(), targetFaction);
        Inventory inv = inv("Pick their claim", 54);
        begin(p, "CLAIMPICK", inv, "nav:CLAIMS");
        List<String> keys = new ArrayList<>(target.claims());
        int slot = 0;
        for (String key : slice(p, "CLAIMPICK", keys, 42)) {
            // 1.2.7 tail fix (re-audit NEW-1): the row names the fee
            // (fabricationCost() — the read fabricate() charges) and
            // says a confirm follows; the click no longer spends.
            act(p, inv, slot++, item(Material.MAP, "§e" + key,
                    "§7Held by " + target.name(),
                    "§7Fabricating costs §f" + (int) manager.fabricationCost() + " §7from your faction treasury (paid to the target realm)",
                    "§eClick: a confirm follows"), "fab:" + key);
        }
        pager(p, inv, "CLAIMPICK", keys.size(), 42, 45, 46, 47);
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
        List<ItemStack> rows = new ArrayList<>();
        for (var w : manager.factions().wars()) {
            if (!w.active()) continue;
            UUID enemy = null;
            if (w.a().equals(f.id())) enemy = w.b();
            else if (w.b().equals(f.id())) enemy = w.a();
            if (enemy == null) continue;
            double mine = manager.exhaustionOf(f.id());
            double theirs = manager.exhaustionOf(enemy);
            // §C3: espionage narrows the fog when NPCs reports a width; otherwise the config default rules (1.0.0 behaviour).
            double fog = manager.enemyFogWidth(f.id(), enemy);
            double[] band = ExhaustionMath.foggedBand(theirs, fog);
            rows.add(item(Material.IRON_SWORD, "§eWar with " + manager.nameOf(enemy),
                    "§7Your exhaustion: §f" + (int) mine + " (" + ExhaustionMath.band(mine, high, extreme) + ")",
                    "§7Their exhaustion: §f~" + (int) band[0] + "–" + (int) band[1] + " (estimate — spies would narrow it)",
                    "§7Score: §f" + (int) w.scoreFor(f.id()) + " — " + (int) w.scoreFor(enemy),
                    mine >= extreme ? "§cPEACE PRESSURE: CRITICAL — your people are near breaking." :
                    mine >= high ? "§ePeace pressure is rising at home." : "§7Your people endure."));
        }
        int slot = 0;
        for (ItemStack row : slice(p, "WAR", rows, 42)) inv.setItem(slot++, row);
        pager(p, inv, "WAR", rows.size(), 42, 45, 46, 47);
        if (rows.isEmpty()) inv.setItem(4, item(Material.WHITE_BANNER, "§aYour faction is at peace",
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
        double bill = 0;
        List<ItemStack> held = new ArrayList<>();
        for (OccupationRec o : d.occupations) {
            if (!o.holder.equals(f.id())) continue;
            double g = com.argutus.crown.logic.OccupationMath.garrisonRequired(o.settling, o.foreignness, garrisonBase);
            bill += g; // the bill sums ALL held records on both legs — only the per-claim rows page
            held.add(item(Material.CHAINMAIL_CHESTPLATE, "§e" + o.claimKey,
                    "§7Settling: §f" + (int) o.settling + "%",
                    "§7Garrison need: §f" + String.format("%.1f", g) + " soldiers (the Director posts them)",
                    "§7Taken from: §f" + manager.nameOf(o.previousOwner)));
        }
        int slot = 0;
        for (ItemStack row : slice(p, "OCC_HELD", held, 33)) inv.setItem(slot++, row);
        pager(p, inv, "OCC_HELD", held.size(), 33, 33, 34, 35);
        inv.setItem(45, item(Material.PAPER, "§eTotal garrison bill: §f" + String.format("%.1f", bill) + " soldiers",
                "§7Unsettled land yields less and grows nothing.",
                "§7It settles on its own — cores, kin and temples speed it. Nothing here needs you."));
        List<ItemStack> lost = new ArrayList<>();
        for (OccupationRec o : d.occupations) {
            if (o.previousOwner == null || !o.previousOwner.equals(f.id()) || o.holder.equals(f.id())) continue;
            lost.add(item(Material.BARRIER, "§cYour land under " + manager.nameOf(o.holder),
                    "§7" + o.claimKey + " — settling " + (int) o.settling + "% into their rule"));
        }
        slot = 36;
        for (ItemStack row : slice(p, "OCC_LOST", lost, 8)) inv.setItem(slot++, row);
        pager(p, inv, "OCC_LOST", lost.size(), 8, 50, 51, 52);
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ coalition

    public void openCoalition(Player p) {
        var f = factionOf(p);
        if (f == null) { openHub(p); return; }
        Inventory inv = inv("Coalitions", 54);
        begin(p, "COALITION", inv);
        var d = manager.data();
        List<CoalitionRec> visible = new ArrayList<>();
        for (CoalitionRec c : d.coalitions) {
            if ("RESOLVED".equals(c.status)) continue;
            if (c.target.equals(f.id()) || c.members.contains(f.id()) || c.invited.contains(f.id())) visible.add(c);
        }
        int slot = 0;
        for (CoalitionRec c : slice(p, "COALITION", visible, 42)) {
            boolean mine = c.target.equals(f.id());
            boolean invited = c.invited.contains(f.id());
            List<String> names = new ArrayList<>();
            for (UUID m : c.members) names.add(manager.nameOf(m));
            act(p, inv, slot++, item(Material.BELL, (mine ? "§cAgainst YOU: " : "§eCoalition against ") + manager.nameOf(c.target),
                    "§7Status: §f" + c.status,
                    "§7Members: §f" + (names.isEmpty() ? "none yet" : String.join(", ", names)),
                    invited ? "§aClick to join the stance" : mine ? "§7Infamy " + (int) manager.infamyOf(f.id())
                            + " — let it cool below the line and this dissolves." : "§7You stand with them."),
                    "coalition:" + c.id);
        }
        pager(p, inv, "COALITION", visible.size(), 42, 45, 46, 47);
        if (visible.isEmpty()) inv.setItem(4, item(Material.WHITE_BANNER, "§aNo coalitions are forming",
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
        // World unions (1.2.2 parity: the text leg's /crown unions list
        // and unions info <faction> had no GUI twin — read-only items
        // carrying the same facts the text info prints). 1.2.4 (PD-C6):
        // world unions and pretenders no longer share one slot window —
        // each list pages in its own window, so a crowded world can
        // never starve the pretenders of slots entirely.
        List<UnionRec> world = new ArrayList<>();
        for (UnionRec other : d.unions)
            if ("ACTIVE".equals(other.status) && !other.senior.equals(f.id()) && !other.junior.equals(f.id())) world.add(other);
        int slot = 9;
        for (UnionRec other : slice(p, "UNIONS_WORLD", world, 17)) {
            long otherAssent = manager.warAssentExpiry(other.junior);
            inv.setItem(slot++, item(Material.GOLDEN_APPLE, "§6Union: " + manager.nameOf(other.senior) + " + " + manager.nameOf(other.junior),
                    "§7Sovereign: §f" + other.sovereignName,
                    "§7" + manager.nameOf(other.senior) + " is the SENIOR partner",
                    "§7Age: §f" + (CrownManager.today() - other.sinceDay) + " days · Strain: §f" + (int) other.strain
                            + " · Status: §f" + other.status,
                    "§7Law: no tribute · mutual defence automatic · the junior's separate wars need the sovereign's assent",
                    "§7War assent: §f" + (otherAssent >= 0 ? "GRANTED until day " + otherAssent : "not granted"),
                    "§7United Kingdom: §f" + (manager.unitedKingdomUnlocked(other) ? "UNLOCKED" : "locked")));
        }
        pager(p, inv, "UNIONS_WORLD", world.size(), 17, 26, 27, 28);
        // Pretenders elsewhere — fundable foreign policy
        List<PretenderRec> pretenders = new ArrayList<>();
        for (PretenderRec pr : d.pretenders)
            if ("ACTIVE".equals(pr.status) && !pr.faction.equals(f.id())) pretenders.add(pr);
        slot = 29;
        for (PretenderRec pr : slice(p, "UNIONS_PRET", pretenders, 16)) {
            act(p, inv, slot++, item(Material.WITHER_SKELETON_SKULL, "§e" + pr.claimantName + " vs " + manager.nameOf(pr.faction),
                    "§7Claim strength: §f" + (int) pr.strength,
                    "§7Funded so far: §f" + (int) pr.fundingTotal,
                    // 1.2.6 GUI-flow fix (audit S2): the step price is
                    // printed where the click happens — it was stated
                    // nowhere in the panel, and repeat clicks kept
                    // spending it blind.
                    "§7Click to fund one step — §f" + (int) manager.pretenderFundStep() + " §7from your treasury to the claimant's purse/fund"), "fund:" + pr.id);
        }
        pager(p, inv, "UNIONS_PRET", pretenders.size(), 16, 50, 51, 52);
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ charters (§C12.11 — full parity with /crown charters)

    public void openCharters(Player p) {
        Inventory inv = inv("Charters", 54);
        begin(p, "CHARTERS", inv);
        var d = manager.data();
        var engine = manager.charters();
        // 1.2.4 (PD-C1): held and non-held charters form ONE combined
        // list (yours first, then the read-only public rows, as before)
        // and the combined list pages — the old shared slot counter
        // silently dropped every charter past the 36th, held or not,
        // while text charters list iterates uncapped.
        List<com.argutus.crown.model.CharterRec> combined = new ArrayList<>();
        for (var c : d.charters) if (engine.holderSide(p, c)) combined.add(c);
        // 1.2.2 parity: the text leg's /crown charters info <id> shows any
        // charter's public facts to anyone; the GUI list was holder-only,
        // leaving non-holders no path to the same facts. Other charters
        // list read-only below yours — the detail view itself withholds
        // holder actions and discovery locations from non-holders.
        for (var c : d.charters) if (!engine.holderSide(p, c)) combined.add(c);
        int slot = 0;
        for (var c : slice(p, "CHARTERS", combined, 36)) {
            if (engine.holderSide(p, c)) {
                act(p, inv, slot++, item(Material.COMPASS, "§6" + c.id + " — " + c.clazz + " charter",
                        "§7Holder: §f" + engine.holderDisplay(c),
                        "§7Region: §f" + c.world + " " + c.centerCx + "," + c.centerCz + " (radius " + c.radius + ")",
                        "§7State: §f" + c.state + " §7· until day " + c.expiryDay,
                        "§7Discoveries: §f" + d.discoveriesOf(c.id).size(),
                        "§7Click for detail, renew, discoveries, sale"), "charter:" + c.id);
            } else {
                act(p, inv, slot++, item(Material.MAP, "§7" + c.id + " — " + c.clazz + " charter (not yours)",
                        "§7Holder: §f" + engine.holderDisplay(c),
                        "§7Region: §f" + c.world + " " + c.centerCx + "," + c.centerCz + " (radius " + c.radius + ")",
                        "§7State: §f" + c.state + " §7· until day " + c.expiryDay,
                        // 1.2.3 parity: the text leg's charters info prints the
                        // discovery + prospect counts to anyone; both GUI views
                        // now carry them from the same data reads.
                        "§7Discoveries: §f" + d.discoveriesOf(c.id).size() + " §7· Prospects: §f" + d.prospectsOf(c.id).size(),
                        "§7Public facts only — click to view"), "charter:" + c.id);
            }
        }
        pager(p, inv, "CHARTERS", combined.size(), 36, 50, 51, 52);
        if (combined.isEmpty()) inv.setItem(4, item(Material.PAPER, "§7You hold no charters",
                "§7Buy one below and walk it. A charter is bought",
                "§7once and ridden — no upkeep, ever."));
        inv.setItem(36, item(Material.PAPER, "§eFrontier Bounty Fund: §f" + (int) d.bountyFund,
                "§7Fed ONLY by charter fees. It pays discovery and",
                "§7threat bounties — and nothing when it is empty."));
        // 1.2.2 parity: the text leg centres an issue on [here|chunkX,chunkZ];
        // the GUI was here-only. The centre button below names a centre in
        // chat (the company-id capture pattern); issue buttons then centre
        // there, in the world you are standing in — exactly the text rule.
        String pref = centrePref.get(p.getUniqueId());
        act(p, inv, 37, item(Material.COMPASS, "§eIssue centre: §f" + (pref == null ? "HERE — your current chunk" : "chunk " + pref),
                "§7Click to name a centre in chat (chunkX,chunkZ),",
                "§7or 'here' to go back to your current chunk.",
                "§7Applies to every Issue button below."), "charter-centre");
        String centreLabel = pref == null ? "(here)" : "(at " + pref + ")";
        var personal = engine.classSpec("PERSONAL");
        var standard = engine.classSpec("STANDARD");
        var grand = engine.classSpec("GRAND");
        act(p, inv, 45, item(Material.LEATHER_BOOTS, "§eIssue PERSONAL charter " + centreLabel,
                "§7Fee " + (int) personal.fee() + " · radius " + personal.radiusChunks() + " · " + personal.days() + " days",
                "§7The loner game. One active per player."), "charter-issue:PERSONAL");
        act(p, inv, 46, item(Material.FILLED_MAP, "§eIssue STANDARD charter " + centreLabel,
                "§7Fee " + (int) standard.fee() + " · radius " + standard.radiusChunks() + " · " + standard.days() + " days",
                "§7Faction treasury pays; leader issues."), "charter-issue:STANDARD");
        act(p, inv, 47, item(Material.END_CRYSTAL, "§eIssue GRAND charter " + centreLabel,
                "§7Fee " + (int) grand.fee() + " · radius " + grand.radiusChunks() + " · " + grand.days() + " days",
                "§7EXCLUSIVE: blocks rival attribution in its ground."), "charter-issue:GRAND");
        act(p, inv, 48, item(Material.EMERALD, "§eIssue COMPANY charter " + centreLabel + "…",
                // 1.2.7 tail fix (re-audit NEW-2): the license fee is
                // the STANDARD class fee (issueCompany charges
                // classSpec("STANDARD").fee()) — printed here, from
                // the same spec read, before the name is ever typed.
                "§7Fee " + (int) standard.fee() + " · radius " + standard.radiusChunks() + " · " + standard.days() + " days",
                "§7Under license: your home faction's leader countersigns",
                "§7when the region touches claims — that treasury pays;",
                "§7Crown licenses claim-free frontier directly, and",
                "§7the fee rides your purse there."), "charter-issue:COMPANY");
        p.openInventory(inv);
    }

    /** The chunk a GUI charter issue centres on: the named centre pref if set, else the player's chunk (the text leg's rule). */
    private int[] centreOf(Player p) {
        String pref = centrePref.get(p.getUniqueId());
        if (pref != null) {
            String[] parts = pref.split(",");
            try { return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])}; }
            catch (Exception ignored) { centrePref.remove(p.getUniqueId()); }
        }
        return new int[]{p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4};
    }

    public void openCharterDetail(Player p, String charterId) {
        var d = manager.data();
        var c = d.charterById(charterId);
        if (c == null) { openCharters(p); return; }
        var engine = manager.charters();
        Inventory inv = inv("Charter " + c.id, 27);
        begin(p, "CHARTER", inv, "nav:CHARTERS");
        inv.setItem(4, item(Material.COMPASS, "§6" + c.id + " — " + c.clazz + " charter",
                "§7Holder: §f" + engine.holderDisplay(c),
                "§7Region: §f" + c.world + " " + c.centerCx + "," + c.centerCz + " (radius " + c.radius + ")",
                "§7State: §f" + c.state + " §7· issued day " + c.issuedDay + " · until day " + c.expiryDay,
                "§7Discoveries: §f" + d.discoveriesOf(c.id).size() + " §7· Prospects: §f" + d.prospectsOf(c.id).size(),
                "§7Rights while live: claim discount · exploitation · first refusal"));
        if (engine.holderSide(p, c)) {
            // 1.2.6 GUI-flow fix (audit S3): the renewal CHARGE is
            // printed where the click happens, not just "the renewal
            // factor" — and the click itself confirms (see dispatch).
            double renewQuote = engine.renewalQuote(c.id);
            act(p, inv, 10, item(Material.CLOCK, "§eRenew", "§7Fresh term: §f" + (renewQuote >= 0 ? (int) renewQuote : 0)
                    + " §7(class fee × renewal factor);",
                    "§7discoveries ride on, triumph not re-counted",
                    "§eClick: confirm the charge"), "charter-renew:" + c.id);
            act(p, inv, 12, item(Material.BOOK, "§eDiscoveries", "§7What this charter has found —",
                    "§7locations shown only to the holder"), "charter-discoveries:" + c.id);
            act(p, inv, 14, item(Material.EMERALD, "§eSell…", "§7Holder + remaining term transfer;",
                    "§7recorded discoveries stay credited to their finders"), "charter-sell:" + c.id);
        }
        // 1.2.8 (shipped-code audit NEW-1): a standing sale offer
        // renders on the charter's own page — the answerer gets the
        // door to answer it, the opener the door to withdraw it, the
        // holder side the fact of it. Nobody else sees a pending
        // bargain, and no money has moved yet.
        var offer = d.openOfferFor(c.id);
        if (offer != null) {
            if (p.getUniqueId().toString().equals(offer.openerKey)) {
                act(p, inv, 16, item(Material.PAPER, "§eYour offer " + offer.id + " stands",
                        "§7" + offer.buyerName + " may take this charter for §f" + (int) offer.price,
                        "§7Nothing moves until they accept.",
                        "§cClick: withdraw the offer"), "charter-salewithdraw:" + offer.id);
            } else if (engine.offersAwaiting(p).contains(offer)) {
                act(p, inv, 16, item(Material.EMERALD, "§aSale offer " + offer.id + ": " + (int) offer.price,
                        "§7" + offer.sellerName + " offers you this charter for §f" + (int) offer.price,
                        "§7Click: answer the offer — accepting pays from",
                        "§7" + ("PLAYER".equals(offer.buyerKind) ? "your purse" : "your faction treasury")), "charter-offer:" + offer.id);
            } else if (engine.holderSide(p, c)) {
                inv.setItem(16, item(Material.PAPER, "§7Sale offer " + offer.id + " stands",
                        "§7Offered to §f" + offer.buyerName + " §7for §f" + (int) offer.price,
                        "§7It completes only on their acceptance."));
            }
        }
        p.openInventory(inv);
    }

    /**
     * The answer panel for a standing sale offer (1.2.8, audit
     * NEW-1): the terms on the screen, ACCEPT pays from the buyer's
     * own rail, DECLINE leaves everything untouched. This is the
     * click the pre-1.2.8 sale never had — the buyer's.
     */
    public void openSaleOffer(Player p, String offerId) {
        var d = manager.data();
        var o = d.saleOfferById(offerId);
        if (o == null) { openCharters(p); return; }
        var c = d.charterById(o.charterId);
        if (c == null) { openCharters(p); return; }
        Inventory inv = inv("Offer " + o.id, 27);
        begin(p, "SALEOFFER", inv, "charter:" + c.id);
        inv.setItem(4, item(Material.PAPER, "§e" + o.sellerName + " offers charter " + c.id,
                "§7Price: §f" + (int) o.price + " §7from " + ("PLAYER".equals(o.buyerKind) ? "your purse" : "your faction treasury"),
                "§7Holder and remaining term transfer on acceptance;",
                "§7recorded discoveries stay credited to their finders.",
                "§7Status: §f" + o.status));
        if ("OPEN".equals(o.status)) {
            act(p, inv, HubLayout.CONFIRM_YES_SLOT, item(Material.EMERALD_BLOCK, "§aACCEPT — pay " + (int) o.price,
                    "§7The money moves on this click, and the charter with it."), "charter-saleaccept:" + o.id);
            act(p, inv, HubLayout.CONFIRM_NO_SLOT, item(Material.REDSTONE_BLOCK, "§cDECLINE",
                    "§7Refuse the offer. Nothing moves; the charter stays theirs."), "charter-saledecline:" + o.id);
        }
        p.openInventory(inv);
    }

    public void openCharterDiscoveries(Player p, String charterId) {
        var d = manager.data();
        var c = d.charterById(charterId);
        if (c == null) { openCharters(p); return; }
        discoveriesOf.put(p.getUniqueId(), charterId);
        Inventory inv = inv("Discoveries — " + c.id, 54);
        begin(p, "DISCOVERIES", inv, "charter:" + charterId);
        var discoveries = d.discoveriesOf(c.id);
        int slot = 0;
        for (var disc : slice(p, "DISC", discoveries, 33)) {
            act(p, inv, slot++, item(disc.major ? Material.END_CRYSTAL : Material.PAPER,
                    "§e" + disc.typeId.replace('_', ' ') + " §7(" + disc.id + ")",
                    "§7At §f" + disc.world + " " + disc.ax + "," + disc.ay + "," + disc.az,
                    "§7Found day " + disc.day + " by " + org.bukkit.Bukkit.getOfflinePlayer(disc.discoverer).getName(),
                    disc.major ? "§7MAJOR — rights attach" : "§7Minor — loot window only",
                    disc.pacified ? "§aPACIFIED" : "§7Not pacified",
                    "§7Guests named: §f" + disc.guests.size() + " §7(click to manage)"), "discovery:" + disc.id);
        }
        pager(p, inv, "DISC", discoveries.size(), 33, 33, 34, 35);
        if (discoveries.isEmpty()) inv.setItem(4, item(Material.PAPER, "§7Nothing found yet", "§7Walk the region. The frontier speaks to charter holders."));
        List<String[]> prospects = new ArrayList<>();
        for (String pr : d.prospects) {
            if (!pr.startsWith(c.id + "|")) continue;
            String[] parts = pr.split("\\|", 4);
            if (parts.length == 4) prospects.add(parts);
        }
        slot = 36;
        for (String[] parts : slice(p, "PROSPECTS", prospects, 9)) {
            inv.setItem(slot++, item(Material.SPYGLASS, "§eProspect: " + parts[2],
                    "§7Near §f" + parts[3] + " §7(day " + parts[1] + ")", "§7Approximate — counts, not veins. No rights ride on it."));
        }
        pager(p, inv, "PROSPECTS", prospects.size(), 9, 50, 51, 52);
        p.openInventory(inv);
    }

    public void openDiscoveryDetail(Player p, String discoveryId) {
        var d = manager.data();
        var disc = d.discoveryById(discoveryId);
        if (disc == null) { openCharters(p); return; }
        discoveryOf.put(p.getUniqueId(), discoveryId);
        var engine = manager.charters();
        Inventory inv = inv("Discovery " + disc.id, 27);
        begin(p, "DISCOVERY", inv, "charter-discoveries:" + disc.charterId);
        inv.setItem(4, item(Material.COMPASS, "§e" + disc.typeId.replace('_', ' ') + " §7(" + disc.id + ")",
                "§7At §f" + disc.world + " " + disc.ax + "," + disc.ay + "," + disc.az,
                "§7Charter: §f" + disc.charterId + " §7· found day " + disc.day));
        List<String> guests = new ArrayList<>(disc.guests);
        int slot = 9;
        for (String g : slice(p, "GUESTS", guests, 8)) {
            var off = org.bukkit.Bukkit.getOfflinePlayer(java.util.UUID.fromString(g));
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§eGuest: " + off.getName(),
                    "§7Named by hand for THIS structure (R19).", "§cClick to unname"), "charter-unguest:" + disc.id + ":" + g);
        }
        pager(p, inv, "GUESTS", guests.size(), 8, 24, 25, 26);
        act(p, inv, 18, item(Material.WRITABLE_BOOK, "§eName a guest…",
                "§7Pick an online player. Per structure, by hand —",
                "§7alliances never auto-extend (R19)."), "charter-guestpick:" + disc.id);
        // 1.2.2 parity: first-refusal release + buyclaim were text-only
        // (this panel's lore even deferred to the text twin). The engine
        // holder-gates both, exactly as the text leg relies on.
        // 1.2.6 GUI-flow fix (audit L1/S4): buyclaim moves OFF slot 22 —
        // that is the Back arrow's seat on every 27-slot panel, and this
        // panel's only audience is the holder who gets buyclaim, so the
        // panel never had a Back and a habitual Back click SPENT. The
        // slots now come from HubLayout, and the lore prints the price.
        var charter = d.charterById(disc.charterId);
        if (charter != null && engine.holderSide(p, charter)) {
            act(p, inv, HubLayout.DISCOVERY_RELEASE_SLOT, item(Material.LEAD, "§eRelease first refusal",
                    "§7Give up the veto over this find; if a third party",
                    "§7holds the ground, compensation flows to you."), "charter-release:" + disc.id);
            double buyQuote = engine.buyClaimQuote(disc.id);
            act(p, inv, HubLayout.DISCOVERY_BUYCLAIM_SLOT, item(Material.EMERALD, "§eBuy their claim (buyclaim)",
                    "§7Buy a third party's claim over this find",
                    buyQuote >= 0 ? "§7at its paid cost: §f" + (int) buyQuote + " §7(a confirm follows)"
                                  : "§7at the cost they paid for it (a confirm follows)"), "charter-buyclaim:" + disc.id);
        }
        p.openInventory(inv);
    }

    public void openCharterSellPicker(Player p, String charterId) {
        sellPickOf.put(p.getUniqueId(), charterId);
        Inventory inv = inv("Sell " + charterId + " to…", 54);
        begin(p, "SELLPICK", inv, "charter:" + charterId);
        List<Player> buyers = new ArrayList<>();
        for (Player online : org.bukkit.Bukkit.getOnlinePlayers()) if (!online.equals(p)) buyers.add(online);
        int slot = 0;
        for (Player online : slice(p, "SELL_PLAYERS", buyers, 24)) {
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + online.getName(),
                    "§7Sell to this player — you will name the price in chat;",
                    "§7it becomes an OFFER they must accept (1.2.8)"), "charter-sellto:" + charterId + ":PLAYER:" + online.getName());
        }
        pager(p, inv, "SELL_PLAYERS", buyers.size(), 24, 24, 25, 26);
        var factions = manager.factions().allFactions();
        slot = 27;
        for (var fac : slice(p, "SELL_FACTIONS", factions, 18)) {
            act(p, inv, slot++, item(Material.WHITE_BANNER, "§e" + fac.name(),
                    "§7Sell to this faction — you will name the price in chat;",
                    "§7its leader must accept the offer (1.2.8)"), "charter-sellto:" + charterId + ":FACTION:" + fac.id());
        }
        pager(p, inv, "SELL_FACTIONS", factions.size(), 18, 50, 51, 52);
        p.openInventory(inv);
    }

    public void openGuestPicker(Player p, String discoveryId) {
        guestPickOf.put(p.getUniqueId(), discoveryId);
        Inventory inv = inv("Name a guest at " + discoveryId, 54);
        begin(p, "GUESTPICK", inv, "discovery:" + discoveryId);
        List<Player> online = new ArrayList<>(org.bukkit.Bukkit.getOnlinePlayers());
        int slot = 0;
        for (Player o : slice(p, "GUESTPICK", online, 42)) {
            act(p, inv, slot++, item(Material.PLAYER_HEAD, "§e" + o.getName(),
                    "§7Name this player a guest at the structure"), "charter-guest:" + discoveryId + ":" + o.getName());
        }
        pager(p, inv, "GUESTPICK", online.size(), 42, 45, 46, 47);
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ chat capture (1.2.8: the shared discipline, audit NEW-5/NEW-6)

    /** Arm a chat capture. Its prompt (sent by the caller) names the five-minute window and the cancel word — the armed state is visible. */
    private void armCapture(Player p, String kind, String payload) {
        captures.put(p.getUniqueId(), new ChatCapture.Armed(kind, payload, System.currentTimeMillis()));
    }

    /**
     * Nothing armed survives a relog (1.2.8, audit NEW-5): captures
     * and confirm routing are session state. The plugin had no quit
     * handler at all before this fix.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        captures.remove(u);
        String a = confirmOf.remove(u);
        confirmBackOf.remove(u);
        if (a != null) confirmGate.cancel(u + "|" + a);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        ChatCapture.Armed armed = captures.get(p.getUniqueId());
        if (armed == null) return;
        if (!ChatCapture.live(armed.armedAtMillis(), System.currentTimeMillis(), ChatCapture.WINDOW_MS)) {
            // The window lapsed: the capture consumes NOTHING — this
            // message posts as ordinary chat (the house rule).
            captures.remove(p.getUniqueId());
            return;
        }
        captures.remove(p.getUniqueId());
        e.setCancelled(true);
        String msg = e.getMessage().trim();
        boolean cancel = msg.equalsIgnoreCase("cancel");
        switch (armed.kind()) {
            case "CENTRE" -> Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                if (cancel) { p.sendMessage("§7[Crown] Centre unchanged."); openCharters(p); return; }
                if (msg.equalsIgnoreCase("here")) {
                    centrePref.remove(p.getUniqueId());
                    p.sendMessage("§e[Crown] Issue centre: HERE — your current chunk.");
                    openCharters(p);
                    return;
                }
                String[] xy = msg.split(",");
                try {
                    int cx = Integer.parseInt(xy[0].trim()), cz = Integer.parseInt(xy[1].trim());
                    centrePref.put(p.getUniqueId(), cx + "," + cz);
                    p.sendMessage("§e[Crown] Issue centre set to chunk " + cx + "," + cz + " (in the world you stand in when you issue).");
                } catch (Exception ex) {
                    p.sendMessage("§c[Crown] That was not chunkX,chunkZ — centre unchanged.");
                }
                openCharters(p);
            });
            case "SELL" -> Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                String[] parts = armed.payload().split("\\|", 3);
                // 1.2.8 (audit NEW-6): cancel AND completion return the
                // seller to a panel — the sell picker on cancel, the
                // charter's page on completion — where the centre flow
                // already proved the return pattern. And completion no
                // longer EXECUTES a sale (audit NEW-1): the typed price
                // opens an offer the buyer side must accept.
                if (cancel) { p.sendMessage("§7[Crown] Sale cancelled."); openCharterSellPicker(p, parts[0]); return; }
                double price;
                try { price = Double.parseDouble(msg); }
                catch (NumberFormatException ex) { p.sendMessage("§c[Crown] That was not a price — sale cancelled."); openCharterSellPicker(p, parts[0]); return; }
                if (parts[1].equals("PLAYER")) {
                    Player buyer = Bukkit.getPlayerExact(parts[2]);
                    if (buyer == null) { p.sendMessage("§c[Crown] That buyer is no longer online — no offer was made."); openCharterSellPicker(p, parts[0]); return; }
                    p.sendMessage("§e[Crown] " + manager.charters().offerSaleToPlayer(p, parts[0], buyer, price));
                } else {
                    p.sendMessage("§e[Crown] " + manager.charters().offerSaleToFaction(p, parts[0], UUID.fromString(parts[2]), price));
                }
                openCharterDetail(p, parts[0]);
            });
            case "COMPANY" -> Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                // 1.2.8 (audit NEW-6): cancel returns to the Charters
                // panel, as the centre capture always did.
                if (cancel) { p.sendMessage("§7[Crown] Company charter cancelled."); openCharters(p); return; }
                int[] issueCentre = centreOf(p);
                p.sendMessage("§e[Crown] " + manager.charters().issueCompany(p, msg,
                        p.getWorld().getName(), issueCentre[0], issueCentre[1]));
                openCharters(p);
            });
            case "UNION" -> Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                UUID target = UUID.fromString(armed.payload());
                // 1.2.8 (audit NEW-6): cancel returns to the union
                // target picker the capture was armed from; completion
                // lands on Diplomacy, where proposals live.
                if (cancel) { p.sendMessage("§7[Crown] Union proposal cancelled."); openTargets(p, "UNION"); return; }
                var f = factionOf(p);
                if (f == null) return;
                // 1.2.5 parity (V8): leader-gated overload — the capture may
                // complete after the clicker lost leadership; execution re-judges.
                p.sendMessage("§e[Crown] " + manager.propose(p.getUniqueId(), f.id(), target, "UNION", "VASSAL", msg));
                openDiplomacy(p);
            });
            default -> { }
        }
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
        dispatch(p, action, e.isShiftClick());
    }

    /**
     * One click, dispatched. Extracted from onClick (1.2.6) so the
     * Back arrow and the confirm screen can re-dispatch an action
     * string through the exact same switch a real click takes.
     */
    private void dispatch(Player p, String action, boolean shiftClick) {
        var f = factionOf(p);
        String[] parts = action.split(":", 3);
        switch (parts[0]) {
            case "back" -> dispatch(p, backOf.getOrDefault(p.getUniqueId(), "nav:HUB"), false);
            case "confirmgo" -> {
                String a = confirmOf.remove(p.getUniqueId());
                String r = confirmBackOf.remove(p.getUniqueId());
                if (a == null) { openHub(p); return; }
                if (confirmGate.grant(p.getUniqueId() + "|" + a, System.currentTimeMillis(), CONFIRM_WINDOW_MS))
                    dispatch(p, a, false);
                else {
                    p.sendMessage("§7[Crown] That confirmation expired — nothing was done.");
                    if (r != null) dispatch(p, r, false); else openHub(p);
                }
            }
            case "confirmstop" -> {
                String a = confirmOf.remove(p.getUniqueId());
                String r = confirmBackOf.remove(p.getUniqueId());
                if (a != null) confirmGate.cancel(p.getUniqueId() + "|" + a);
                if (r != null) dispatch(p, r, false); else openHub(p);
            }
            case "nav" -> {
                switch (parts[1]) {
                    case "HUB" -> openHub(p);
                    case "STATUS" -> openStatus(p);
                    case "STATUSPICK" -> { resetPages(p, "STATUSPICK"); openStatusPicker(p); }
                    case "DIPLOMACY" -> { resetPages(p, "DIPLOMACY_SUBJ", "DIPLOMACY_PROP"); openDiplomacy(p); }
                    case "CLAIMS" -> { resetPages(p, "CLAIMS", "FABS"); openClaims(p); }
                    case "WAR" -> { resetPages(p, "WAR"); openWar(p); }
                    case "MISSIONS" -> openMissions(p);
                    case "OCCUPATION" -> { resetPages(p, "OCC_HELD", "OCC_LOST"); openOccupation(p); }
                    case "COALITION" -> { resetPages(p, "COALITION"); openCoalition(p); }
                    case "UNIONS" -> { resetPages(p, "UNIONS_WORLD", "UNIONS_PRET"); openUnions(p); }
                    case "CHARTERS" -> { resetPages(p, "CHARTERS"); openCharters(p); }
                    default -> openHub(p);
                }
            }
            case "page" -> {
                // 1.2.4 (PD-C1…PD-C7): a page turn re-opens the same
                // panel at the adjacent page — panel context (flow
                // mode/target, picker ids) is read back from the maps
                // the panel itself recorded when it rendered.
                String key = parts[1];
                setPage(p, key, page(p, key) + Integer.parseInt(parts[2]));
                switch (key) {
                    case "STATUSPICK" -> openStatusPicker(p);
                    case "TARGETS" -> openTargets(p, flowMode.getOrDefault(p.getUniqueId(), "SUBJUGATE"));
                    case "CLAIMPICK" -> { UUID t = flowTarget.get(p.getUniqueId()); if (t != null) openClaimPick(p, t); else openClaims(p); }
                    case "DIPLOMACY_SUBJ", "DIPLOMACY_PROP" -> openDiplomacy(p);
                    case "CLAIMS", "FABS" -> openClaims(p);
                    case "WAR" -> openWar(p);
                    case "OCC_HELD", "OCC_LOST" -> openOccupation(p);
                    case "COALITION" -> openCoalition(p);
                    case "UNIONS_WORLD", "UNIONS_PRET" -> openUnions(p);
                    case "CHARTERS" -> openCharters(p);
                    case "DISC", "PROSPECTS" -> { String id = discoveriesOf.get(p.getUniqueId()); if (id != null) openCharterDiscoveries(p, id); else openCharters(p); }
                    case "GUESTS" -> { String id = discoveryOf.get(p.getUniqueId()); if (id != null) openDiscoveryDetail(p, id); else openCharters(p); }
                    case "SELL_PLAYERS", "SELL_FACTIONS" -> { String id = sellPickOf.get(p.getUniqueId()); if (id != null) openCharterSellPicker(p, id); else openCharters(p); }
                    case "GUESTPICK" -> { String id = guestPickOf.get(p.getUniqueId()); if (id != null) openGuestPicker(p, id); else openCharters(p); }
                    default -> openHub(p);
                }
            }
            case "statusof" -> openStatus(p, manager.factions().byId(UUID.fromString(parts[1])));
            case "charter" -> openCharterDetail(p, parts[1]);
            case "charter-centre" -> {
                armCapture(p, "CENTRE", "");
                p.closeInventory();
                p.sendMessage("§e[Crown] Type the issue centre as chunkX,chunkZ within 5 minutes (or 'here' to reset, 'cancel' to keep it):");
            }
            case "charter-issue" -> {
                int[] centre = centreOf(p);
                switch (parts[1]) {
                    // 1.2.6 GUI-flow fix (audit S1): issuing spends the
                    // fee — the click confirms the charge first. The
                    // COMPANY path already takes a second step (the
                    // chat-named company), so it gets no confirm screen;
                    // 1.2.7 (re-audit NEW-2) instead prints its fee on
                    // the button and in that chat prompt, before the
                    // committing keystroke.
                    case "PERSONAL", "STANDARD", "GRAND" -> {
                        var spec = manager.charters().classSpec(parts[1]);
                        String where = centrePref.get(p.getUniqueId()) == null
                                ? "here — your current chunk" : "chunk " + centrePref.get(p.getUniqueId());
                        if (askConfirm(p, action, "nav:CHARTERS", "Issue a " + parts[1] + " charter",
                                "§7Fee §f" + (int) spec.fee() + " §7· radius " + spec.radiusChunks() + " · " + spec.days() + " days",
                                "§7Centred at §f" + where + " §7in the world you stand in.")) return;
                        if ("PERSONAL".equals(parts[1]))
                            p.sendMessage("§e[Crown] " + manager.charters().issuePersonal(p,
                                    p.getWorld().getName(), centre[0], centre[1]));
                        else
                            p.sendMessage("§e[Crown] " + manager.charters().issueFaction(p, parts[1],
                                    p.getWorld().getName(), centre[0], centre[1]));
                    }
                    case "COMPANY" -> {
                        armCapture(p, "COMPANY", "");
                        p.closeInventory();
                        // 1.2.7 tail fix (re-audit NEW-2): typing the
                        // name IS the committing step (the capture
                        // issues at once), so the prompt itself names
                        // the fee — quoted from the same STANDARD
                        // spec issueCompany charges.
                        var cspec = manager.charters().classSpec("STANDARD");
                        p.sendMessage("§e[Crown] Name the company the license is for — the license fee is §f"
                                + (int) cspec.fee() + "§e, paid by the touched faction's treasury, or your purse"
                                + " on claim-free frontier (type it in chat within 5 minutes, or 'cancel'):");
                    }
                    default -> { }
                }
                if (!"COMPANY".equals(parts[1])) openCharters(p);
            }
            case "charter-renew" -> {
                // 1.2.6 GUI-flow fix (audit S1/S3): the renewal charge
                // is confirmed, at the quoted price, before it moves.
                double quote = manager.charters().renewalQuote(parts[1]);
                if (askConfirm(p, action, "charter:" + parts[1], "Renew charter " + parts[1],
                        "§7Fresh term — the charge is §f" + (quote >= 0 ? (int) quote : 0) + "§7.",
                        "§7Discoveries ride on; triumph is not re-counted.")) return;
                p.sendMessage("§e[Crown] " + manager.charters().renew(p, parts[1]));
                openCharterDetail(p, parts[1]);
            }
            case "charter-discoveries" -> { resetPages(p, "DISC", "PROSPECTS"); openCharterDiscoveries(p, parts[1]); }
            case "discovery" -> { resetPages(p, "GUESTS"); openDiscoveryDetail(p, parts[1]); }
            case "charter-sell" -> { resetPages(p, "SELL_PLAYERS", "SELL_FACTIONS"); openCharterSellPicker(p, parts[1]); }
            case "charter-sellto" -> {
                // parts[1] = charter id, parts[2] = "PLAYER:name" or "FACTION:uuid"
                String[] rest = parts[2].split(":", 2);
                armCapture(p, "SELL", parts[1] + "|" + rest[0] + "|" + rest[1]);
                p.closeInventory();
                // 1.2.8 (audit NEW-1): the typed price opens an OFFER
                // — the buyer's side accepts before any coin moves —
                // and the prompt says so before the committing step.
                p.sendMessage("§e[Crown] Type the sale price in chat within 5 minutes (or 'cancel'):"
                        + " the price becomes an offer — " + rest[1] + " must accept before any coin moves.");
            }
            case "charter-offer" -> openSaleOffer(p, parts[1]);
            case "charter-saleaccept" -> {
                var o = manager.data().saleOfferById(parts[1]);
                p.sendMessage("§e[Crown] " + manager.charters().acceptSale(p, parts[1]));
                if (o != null) openCharterDetail(p, o.charterId); else openCharters(p);
            }
            case "charter-saledecline" -> {
                var o = manager.data().saleOfferById(parts[1]);
                p.sendMessage("§e[Crown] " + manager.charters().declineSale(p, parts[1]));
                if (o != null) openCharterDetail(p, o.charterId); else openCharters(p);
            }
            case "charter-salewithdraw" -> {
                var o = manager.data().saleOfferById(parts[1]);
                p.sendMessage("§e[Crown] " + manager.charters().withdrawSale(p, parts[1]));
                if (o != null) openCharterDetail(p, o.charterId); else openCharters(p);
            }
            case "charter-release" -> {
                p.sendMessage("§e[Crown] " + manager.charters().releaseRefusal(p, parts[1]));
                openDiscoveryDetail(p, parts[1]);
            }
            case "charter-buyclaim" -> {
                // 1.2.6 GUI-flow fix (audit S1/S4): a treasury purchase
                // confirms first, at the quoted paid cost.
                double quote = manager.charters().buyClaimQuote(parts[1]);
                if (askConfirm(p, action, "discovery:" + parts[1], "Buy their claim",
                        "§7Buy the third party's claim over this find"
                                + (quote >= 0 ? " at its paid cost: §f" + (int) quote : " at the cost they paid for it") + "§7.",
                        "§7The claimer is paid in full; the ground's claim changes hands.")) return;
                p.sendMessage("§e[Crown] " + manager.charters().buyClaim(p, parts[1]));
                openDiscoveryDetail(p, parts[1]);
            }
            case "charter-guestpick" -> { resetPages(p, "GUESTPICK"); openGuestPicker(p, parts[1]); }
            case "charter-guest" -> {
                Player guest = org.bukkit.Bukkit.getPlayerExact(parts[2]);
                // 1.2.8 (shipped-code audit NEW-8): the picker lists
                // only online players, but a guest who logged off
                // between render and click got silence — the click now
                // answers honestly, as every other refusal path does.
                if (guest != null) p.sendMessage("§e[Crown] " + manager.charters().addGuest(p, parts[1], guest));
                else p.sendMessage("§c[Crown] " + parts[2] + " is no longer online — no guest was named.");
                openDiscoveryDetail(p, parts[1]);
            }
            case "charter-unguest" -> {
                // 1.2.6 GUI-flow fix (audit S8): unname acts on the
                // record by UUID — an offline guest is unnamed for
                // real, with a message, instead of the old online-only
                // resolution that silently did nothing.
                p.sendMessage("§e[Crown] " + manager.charters().removeGuest(p, parts[1], java.util.UUID.fromString(parts[2])));
                openDiscoveryDetail(p, parts[1]);
            }
            case "subject" -> openSubject(p, UUID.fromString(parts[1]));
            case "proposal" -> {
                if (f == null) return;
                if (parts.length >= 3 && parts[2].equals("in")) {
                    boolean accept = !shiftClick;
                    // 1.2.6 GUI-flow fix (audit S1): accepting a
                    // proposal creates a bond — it confirms first, with
                    // the terms on the screen. Declining stays one
                    // click: refusal is the safe direction.
                    if (accept) {
                        ProposalRec pr = null;
                        for (ProposalRec x : manager.data().proposals) if (x.id.equals(parts[1])) { pr = x; break; }
                        if (pr != null && askConfirm(p, action, "nav:DIPLOMACY", "Accept this proposal",
                                "§7" + pr.kind + " from §f" + manager.nameOf(pr.fromFaction),
                                pr.kind.equals("UNION") ? "§7Sovereign: §f" + pr.sovereignName : "§7As: §f" + pr.subjectType,
                                "§7The bond stands from this click until it is undone.")) return;
                    }
                    // 1.2.2 parity: leader-gated overload — the text leg's requireLeader, shared.
                    p.sendMessage("§e[Crown] " + manager.respondProposal(p.getUniqueId(), f.id(), parts[1], accept));
                }
                openDiplomacy(p);
            }
            case "flow" -> {
                resetPages(p, "TARGETS");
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
                        armCapture(p, "UNION", target.toString());
                        p.closeInventory();
                        p.sendMessage("§e[Crown] Name the sovereign who wears both crowns (type it in chat within 5 minutes, or 'cancel'):");
                    }
                    case "FABRICATE" -> { resetPages(p, "CLAIMPICK"); openClaimPick(p, target); }
                    case "CHIP" -> {
                        // 1.2.6 GUI-flow fix (audit L3): the pick no
                        // longer spends — the confirm screen does,
                        // naming the target and the chip balance.
                        int chips = manager.data().claimChips.getOrDefault(f.id().toString(), 0);
                        if (askConfirm(p, action, "nav:CLAIMS", "Spend a claim chip",
                                "§7Press a claim on §f" + manager.nameOf(target) + "§7's heartland.",
                                "§7You hold §f" + chips + " §7chip(s); confirming spends one.")) return;
                        p.sendMessage("§e[Crown] " + manager.spendChip(p.getUniqueId(), f.id(), target));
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
                p.sendMessage("§e[Crown] " + manager.propose(p.getUniqueId(), f.id(), target, kind, parts[1], ""));
                openDiplomacy(p);
            }
            case "fab" -> {
                if (f == null) return;
                UUID target = flowTarget.get(p.getUniqueId());
                if (target == null) { openClaims(p); return; }
                // 1.2.7 tail fix (re-audit NEW-1, closing S1): the
                // pick no longer spends — fabricating is a treasury
                // spend, so it routes through the confirm screen at
                // the quoted fee, like every other irreversible.
                // The claim key rides inside the action string
                // ("fab:world:x:z") and the dispatch split caps at
                // three parts, so the key is reassembled here; the
                // confirm re-dispatch carries the same full action,
                // so the key survives the round trip whole.
                String claimKey = parts.length > 2 ? parts[1] + ":" + parts[2] : parts[1];
                if (askConfirm(p, action, "nav:CLAIMS", "Fabricate a claim",
                        "§7Forge a claim on §f" + manager.nameOf(target) + " §7at §f" + claimKey + "§7.",
                        "§7Cost: §f" + (int) manager.fabricationCost() + " §7from your faction treasury, paid to the target realm's treasury.",
                        "§7Your clerks begin the forgery — the ink may be traced.")) return;
                p.sendMessage("§e[Crown] " + manager.fabricate(p.getUniqueId(), f.id(), target, claimKey));
                openClaims(p);
            }
            case "claimview" -> openClaimDetail(p, parts[1]);
            case "claimrenounce" -> {
                if (f == null) return;
                // 1.2.6 GUI-flow fix (audit L2): the renounce executes
                // only behind the confirm screen — never on the row
                // click that used to be the renounce.
                ClaimRec rc = null;
                for (ClaimRec x : manager.data().claims) if (x.id.equals(parts[1])) { rc = x; break; }
                if (rc != null && askConfirm(p, action, "claimview:" + parts[1], "Renounce this claim",
                        "§7Claim on §f" + manager.nameOf(rc.targetFaction) + " §7at §f" + rc.claimKey + "§7 (" + rc.kind + ")",
                        "§7Given up for good — the casus belli and the occupation",
                        "§7relief on that ground end with it.")) return;
                p.sendMessage("§e[Crown] " + manager.renounceClaim(p.getUniqueId(), f.id(), parts[1]));
                openClaims(p);
            }
            case "coalition" -> {
                if (f == null) return;
                // 1.2.6 GUI-flow fix (audit S1): joining a coalition is
                // a public stance — it confirms first.
                if (askConfirm(p, action, "nav:COALITION", "Join this coalition",
                        "§7Your crown stands with them, publicly.",
                        "§7Infamy and obligations follow the stance.")) return;
                p.sendMessage("§e[Crown] " + manager.joinCoalition(p.getUniqueId(), f.id(), parts[1]));
                openCoalition(p);
            }
            case "fund" -> {
                if (f == null) return;
                p.sendMessage("§e[Crown] " + manager.fundPretender(p.getUniqueId(), f.id(), parts[1]));
                openUnions(p);
            }
            case "do" -> {
                if (f == null) return;
                // 1.2.5 parity (V8): every do: action calls the leader-gated
                // overload — the buttons render for leaders only, but a stale
                // panel must not execute after a leadership change; the text
                // leg refuses at execution and now the GUI re-judges too.
                // 1.2.6 GUI-flow fix (audit S1/S5): release, integration,
                // re-assertion and the United Kingdom steps confirm first;
                // and each action returns to the panel it was clicked
                // FROM — the United Kingdom buttons live in Unions and
                // now land back in Unions, not Diplomacy.
                switch (parts[1]) {
                    case "release", "integrate", "reassert" -> {
                        UUID subj = UUID.fromString(parts[2]);
                        String title = switch (parts[1]) {
                            case "release" -> "Release " + manager.nameOf(subj);
                            case "integrate" -> "Begin integrating " + manager.nameOf(subj);
                            default -> "Re-assert rule over " + manager.nameOf(subj);
                        };
                        String[] lines = switch (parts[1]) {
                            case "release" -> new String[]{"§7Freedom, freely given. The bond ends;",
                                    "§7prestige follows. This is not undone from a panel."};
                            case "integrate" -> new String[]{"§7A long, loyal absorption begins —",
                                    "§7the subject's separate crown ends with it."};
                            // 1.2.8 (shipped-code audit NEW-4): the
                            // re-assertion cost is printed on the
                            // confirm, from reassertCost() — the read
                            // reassert() itself charges.
                            default -> new String[]{"§7Put the rising down — at a price",
                                    "§7in coin, legitimacy and blood.",
                                    "§7Cost: §f" + (int) manager.reassertCost() + " §7from your treasury, paid to the subject realm's treasury."};
                        };
                        if (askConfirm(p, action, "subject:" + subj, title, lines)) return;
                        String res = switch (parts[1]) {
                            case "release" -> manager.releaseSubject(p.getUniqueId(), f.id(), subj);
                            case "integrate" -> manager.startIntegration(p.getUniqueId(), f.id(), subj);
                            default -> manager.reassert(p.getUniqueId(), f.id(), subj);
                        };
                        p.sendMessage("§e[Crown] " + res);
                        openDiplomacy(p);
                    }
                    case "unite-propose" -> {
                        if (askConfirm(p, action, "nav:UNIONS", "Propose the United Kingdom",
                                "§7The only peaceful full merge in the world.",
                                "§7Your partner must still confirm it.")) return;
                        p.sendMessage("§e[Crown] " + manager.proposeUnitedKingdom(p.getUniqueId(), f.id()));
                        openUnions(p);
                    }
                    case "unite-confirm" -> {
                        if (askConfirm(p, action, "nav:UNIONS", "Confirm the United Kingdom",
                                "§7The merge completes — two crowns become one.",
                                "§7There is no unmerge.")) return;
                        p.sendMessage("§e[Crown] " + manager.confirmUnitedKingdom(p.getUniqueId(), f.id()));
                        openUnions(p);
                    }
                    case "unite-assent" -> {
                        var u2 = manager.data().unionInvolving(f.id());
                        if (u2 != null) p.sendMessage("§e[Crown] " + manager.grantWarAssent(p.getUniqueId(), f.id(), u2.junior));
                        openUnions(p);
                    }
                    default -> { return; }
                }
            }
            default -> { /* unknown action: ignore */ }
        }
    }
}
