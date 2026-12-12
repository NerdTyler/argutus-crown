package com.argutus.crown;

import com.argutus.crown.hook.FactionsHook;
import com.argutus.crown.logic.CharterMath;
import com.argutus.crown.model.CharterRec;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.DiscoveryRec;
import com.argutus.crown.model.SaleOfferRec;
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
        return p != null && holderSideUuid(p.getUniqueId(), c);
    }

    /** The holder-side test by key — acceptance of a sale offer judges the SELLER's standing after they may have logged off (1.2.8). */
    public boolean holderSideUuid(UUID player, CharterRec c) {
        if (player == null || c == null) return false;
        if (player.equals(c.holderPlayer)) return true;
        if (c.holderFaction != null && m.factions().available()) {
            var f = m.factions().factionOf(player);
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
                              String world, int cx, int cz, String bountyFunderKey) {
        var spec = classSpec(clazz);
        CharterRec c = new CharterRec("CH-" + (++m.data().charterSeq), clazz, kind, holderPlayer, holderFaction,
                company, world, cx, cz, spec.radiusChunks(), today(), today() + spec.days(), m.data().charterSeq);
        // No burned money (Tyler 2026-12-11): the fee's funder rail is
        // recorded so the unspent residual returns on close.
        c.bountyFeesIn = spec.fee();
        c.bountyFunderKey = bountyFunderKey == null ? "" : bountyFunderKey;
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
        CharterRec c = create("PERSONAL", "PLAYER", p.getUniqueId(), null, "", world, cx, cz, "PLAYER:" + p.getUniqueId());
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
        CharterRec c = create(clazz, "FACTION", null, f.id(), "", world, cx, cz, "FACTION:" + f.id());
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
            CharterRec c = create("STANDARD", "COMPANY", p.getUniqueId(), touchedFaction, companyId, world, cx, cz, "FACTION:" + touchedFaction);
            return "Licensed charter " + c.id + " issued to company " + companyId + " (countersigned by "
                    + m.nameOf(touchedFaction) + "), until day " + c.expiryDay + ".";
        }
        if (!chargePlayer(p.getUniqueId(), spec.fee()))
            return "Crown licenses this frontier directly, but the fee (" + (int) spec.fee() + ") rides your purse and it cannot cover it.";
        CharterRec c = create("STANDARD", "COMPANY", p.getUniqueId(), null, companyId, world, cx, cz, "PLAYER:" + p.getUniqueId());
        return "Charter " + c.id + " licensed directly to company " + companyId + " — no lord on that frontier to ask — until day " + c.expiryDay + ".";
    }

    // ---------------------------------------------------------- renewal / trading / void (§C12.2, §C12.8)

    public String renew(Player p, String charterId) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        if ("VOIDED".equals(c.state) || "TRANSFERRED-OUT".equals(c.state)) return "That charter is gone; its rights ended with it.";
        // 1.2.8 (shipped-code audit NEW-7): the gate now IS the rule
        // the code always announced — "faction/company charters renew
        // by their leader/officer". The old shape ran the leader check
        // only for actors who were NOT holderSide, but every member of
        // the holding faction IS holderSide, so any member could spend
        // the faction treasury on a renewal. Personal charters renew
        // by their holder; faction charters by the holding faction's
        // leader; a directly-licensed company charter (no home
        // faction) by the officer it was issued to.
        if ("PLAYER".equals(c.holderKind)) {
            if (!p.getUniqueId().equals(c.holderPlayer)) return "That charter is not yours to renew.";
        } else if (c.holderFaction != null) {
            if (!leaderOf(p, c.holderFaction)) return "Faction and company charters renew by their leader — that signature is not yours.";
        } else if (!p.getUniqueId().equals(c.holderPlayer)) {
            return "That charter is not yours to renew.";
        }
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
        c.bountyFeesIn += fee; // residual accounting (Tyler 2026-12-11)
        if (c.bountyFunderKey == null || c.bountyFunderKey.isBlank())
            c.bountyFunderKey = "PLAYER".equals(c.holderKind) ? "PLAYER:" + c.holderPlayer
                    : c.holderFaction != null ? "FACTION:" + c.holderFaction : "PLAYER:" + p.getUniqueId();
        m.factions().setCharterActive(c.id, true);
        m.save();
        return "Charter " + c.id + " renewed — fresh term until day " + c.expiryDay + ". Its discoveries ride on; its triumph is not re-counted.";
    }

    /**
     * The renewal charge for a charter, quoted at the point of action
     * (1.2.6 GUI-flow fix, audit S3) — renew()'s own formula, read
     * before the click instead of only inside its refusal. -1 when no
     * such charter.
     */
    public double renewalQuote(String charterId) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return -1;
        return CharterMath.renewalFee(classSpec(c.clazz).fee(), cfg("charters.renewal-factor", 0.75));
    }

    // ---------------------------------------------------------- sale offers (§C12.2, 1.2.8 — audit NEW-1)
    //
    // A charter sale is a TWO-PARTY instrument now. Before 1.2.8 the
    // seller's own act executed the sale: sellToPlayer withdrew the
    // seller-typed price straight from the buyer's purse and
    // sellToFaction straight from the buyer faction's treasury — the
    // party whose money moved never confirmed anything; the only
    // brake was the victim's balance. The seller now OPENS an offer
    // (stamped with the opener's key, SaleOfferMath); the buyer side
    // answers it — accept moves the money and the instrument,
    // decline/withdrawal move nothing. Self-answer is impossible,
    // including the leader who opened an offer answering it wearing
    // the buyer faction's hat.

    /** Open a sale offer to a PLAYER. Nothing moves until the buyer accepts. */
    public String offerSaleToPlayer(Player seller, String charterId, Player buyer, double price) {
        CharterRec c = m.data().charterById(charterId);
        String gate = openOfferGate(seller, c, price);
        if (gate != null) return gate;
        if (buyer.getUniqueId().equals(seller.getUniqueId())) return "You cannot sell a charter to yourself.";
        if ("PLAYER".equals(c.holderKind) && buyer.getUniqueId().equals(c.holderPlayer))
            return buyer.getName() + " already holds this charter.";
        SaleOfferRec o = stampOffer(seller, c, "PLAYER", buyer.getUniqueId(), null, buyer.getName(), price);
        buyer.sendMessage("§6[Crown] §f" + seller.getName() + " offers you charter " + c.id + " for " + (int) price
                + " — offer " + o.id + ". Nothing moves unless you accept: /crown charters accept " + o.id
                + " (or open the charter's page). /crown charters decline " + o.id + " refuses it.");
        return offerStandingLine(o, c);
    }

    /** Open a sale offer to a FACTION. Nothing moves until that faction's leader accepts. */
    public String offerSaleToFaction(Player seller, String charterId, UUID buyerFaction, double price) {
        CharterRec c = m.data().charterById(charterId);
        String gate = openOfferGate(seller, c, price);
        if (gate != null) return gate;
        var bf = m.factions().byId(buyerFaction);
        if (bf == null) return "No such faction.";
        if ("FACTION".equals(c.holderKind) && buyerFaction.equals(c.holderFaction))
            return bf.name() + " already holds this charter.";
        SaleOfferRec o = stampOffer(seller, c, "FACTION", null, buyerFaction, bf.name(), price);
        m.notifyLeader(buyerFaction, seller.getName() + " offers your faction charter " + c.id + " for " + (int) price
                + " — offer " + o.id + ". The treasury pays only if you accept: /crown charters accept " + o.id
                + " (or the charter's page). Decline leaves everything untouched.");
        return offerStandingLine(o, c);
    }

    private String offerStandingLine(SaleOfferRec o, CharterRec c) {
        return "Offer " + o.id + " stands: " + o.buyerName + " may take charter " + c.id + " for " + (int) o.price
                + ". Nothing has moved — the sale completes only on their acceptance."
                + " /crown charters withdraw " + o.id + " takes the offer back.";
    }

    /** The gates every offer opening shares: a live charter, the seller on its holder side, a writable price. Null = pass. */
    private String openOfferGate(Player seller, CharterRec c, double price) {
        if (c == null) return "No such charter.";
        if (!"ACTIVE".equals(c.state) || today() > c.expiryDay) return "Only a live charter can be sold.";
        if (!holderSide(seller, c)) return "That charter is not yours to sell.";
        if (!com.argutus.crown.logic.SaleOfferMath.priceValid(price)) return "Price must be a number of 0 or more.";
        return null;
    }

    private SaleOfferRec stampOffer(Player seller, CharterRec c, String buyerKind, UUID buyerPlayer, UUID buyerFaction,
                                    String buyerName, double price) {
        // One OPEN offer per charter: a fresh offer voids the standing one.
        SaleOfferRec old = m.data().openOfferFor(c.id);
        if (old != null) { old.status = "VOID"; }
        SaleOfferRec o = new SaleOfferRec();
        o.id = "SO-" + (++m.data().saleOfferSeq);
        o.charterId = c.id;
        o.openerKey = seller.getUniqueId().toString();
        o.sellerName = seller.getName();
        o.sellerHolderKind = c.holderKind;
        o.sellerHolderPlayer = c.holderPlayer;
        o.sellerHolderFaction = c.holderFaction;
        o.sellerHolderCompany = c.holderCompany;
        o.buyerKind = buyerKind;
        o.buyerPlayer = buyerPlayer;
        o.buyerFaction = buyerFaction;
        o.buyerName = buyerName;
        o.price = price;
        o.status = "OPEN";
        o.openedDay = today();
        m.data().saleOffers.add(o);
        m.save();
        return o;
    }

    /**
     * Is this player the side that ANSWERS this offer — the named
     * buyer, or the buyer faction's leader answering for its
     * treasury? Null = yes; otherwise the refusal. (The self-answer
     * bar is separate: SaleOfferMath.acceptRefused.)
     */
    private String answererRefusal(Player p, SaleOfferRec o) {
        if ("PLAYER".equals(o.buyerKind)) {
            return p.getUniqueId().equals(o.buyerPlayer) ? null : "That offer is addressed to " + o.buyerName + ", not to you.";
        }
        return leaderOf(p, o.buyerFaction) ? null
                : "Only " + o.buyerName + "'s leader answers for its treasury.";
    }

    /** Accept a sale offer: the buyer's money moves, then the instrument. The seller is re-judged against the offer's snapshot. */
    public String acceptSale(Player accepter, String offerId) {
        SaleOfferRec o = m.data().saleOfferById(offerId);
        if (o == null) return "No such sale offer.";
        if (!com.argutus.crown.logic.SaleOfferMath.isOpen(o.status)) return "That offer no longer stands (" + o.status.toLowerCase() + ").";
        String side = answererRefusal(accepter, o);
        if (side != null) return side;
        if (com.argutus.crown.logic.SaleOfferMath.acceptRefused(accepter.getUniqueId().toString(), o.openerKey))
            return "The hand that opened an offer cannot answer it — a sale takes two hands. (If you opened this"
                    + " offer, withdraw it; the buyer side must be a different hand.)";
        CharterRec c = m.data().charterById(o.charterId);
        if (c == null || !"ACTIVE".equals(c.state) || today() > c.expiryDay) {
            o.status = "VOID"; m.save();
            return "The charter is no longer live — the offer is void and nothing moved.";
        }
        if (!com.argutus.crown.logic.SaleOfferMath.holderSnapshotMatches(
                o.sellerHolderKind, String.valueOf(o.sellerHolderPlayer), String.valueOf(o.sellerHolderFaction), o.sellerHolderCompany,
                c.holderKind, String.valueOf(c.holderPlayer), String.valueOf(c.holderFaction), c.holderCompany)) {
            o.status = "VOID"; m.save();
            return "The charter changed hands since the offer was made — the offer is void and nothing moved.";
        }
        if (o.price > 0) {
            boolean charged = "PLAYER".equals(o.buyerKind)
                    ? chargePlayer(accepter.getUniqueId(), o.price)
                    : m.factions().treasuryWithdraw(o.buyerFaction, o.price);
            if (!charged) return ("PLAYER".equals(o.buyerKind) ? "Your purse" : o.buyerName + "'s treasury")
                    + " cannot cover " + (int) o.price + " — the offer stands; nothing moved.";
            if (!paySellerSide(o)) {
                // Refund the buyer on the same rail the charge took.
                // 1.2.9 (code-quality pass, named fix): the refund is
                // CHECKED. A failed refund strands the buyer's money —
                // the charge landed, the seller was not paid, and the
                // make-whole did not land either — so it is logged at
                // SEVERE and named to the buyer; the "nothing moved"
                // line below is only spoken when it is true.
                boolean refunded = "PLAYER".equals(o.buyerKind)
                        ? payPlayer(accepter.getUniqueId(), o.price)
                        : m.factions().treasuryDeposit(o.buyerFaction, o.price);
                if (!refunded) {
                    m.plugin().getLogger().severe("Charter sale " + o.id + ": the seller-side payment rail failed AND the refund of "
                            + o.price + " to the buyer side (" + o.buyerName + ") also failed — the price is stranded out of the buyer's "
                            + ("PLAYER".equals(o.buyerKind) ? "purse" : "treasury") + "; staff must restore it by hand. The offer still stands.");
                    return "The payment rail failed, and the refund of " + (int) o.price + " did not land either — the money is out of your "
                            + ("PLAYER".equals(o.buyerKind) ? "purse" : "treasury") + " and logged for staff to restore. Do not accept again until they have.";
                }
                return "The payment rail failed — nothing moved, and the offer stands.";
            }
        }
        transferHolder(c, o.buyerKind, o.buyerPlayer, o.buyerFaction, "");
        o.status = "ACCEPTED";
        m.core().annals("CHARTER", "Charter " + c.id + " is sold to " + o.buyerName + " for " + (int) o.price
                + " on offer " + o.id + ", accepted by the buyer's own hand"
                + " — holder and remaining term transfer; the Annals keep the finders' names.");
        m.save();
        Player sellerOnline = Bukkit.getPlayer(UUID.fromString(o.openerKey));
        if (sellerOnline != null && !sellerOnline.equals(accepter))
            sellerOnline.sendMessage("§6[Crown] §f" + o.buyerName + " accepted offer " + o.id + " — charter " + c.id
                    + " is theirs, and " + (int) o.price + " reached your side.");
        if (o.sellerHolderFaction != null)
            m.notifyLeader(o.sellerHolderFaction, o.buyerName + " accepted offer " + o.id + " — charter " + c.id
                    + " sold for " + (int) o.price + ".");
        return "Charter " + c.id + " is yours for " + (int) o.price + ". Discoveries already recorded stay credited to their finders; the rights ride with the instrument.";
    }

    /** Pay the seller's side of an accepted offer, on the rail the snapshot holder rides. */
    private boolean paySellerSide(SaleOfferRec o) {
        if ("PLAYER".equals(o.sellerHolderKind)) return payPlayer(UUID.fromString(o.openerKey), o.price);
        if (o.sellerHolderFaction != null) return m.factions().treasuryDeposit(o.sellerHolderFaction, o.price);
        return payPlayer(UUID.fromString(o.openerKey), o.price);
    }

    /** Decline a sale offer (buyer side). Nothing moves; the charter never leaves the seller. */
    public String declineSale(Player decliner, String offerId) {
        SaleOfferRec o = m.data().saleOfferById(offerId);
        if (o == null) return "No such sale offer.";
        if (!com.argutus.crown.logic.SaleOfferMath.isOpen(o.status)) return "That offer no longer stands (" + o.status.toLowerCase() + ").";
        String side = answererRefusal(decliner, o);
        if (side != null) return side;
        o.status = "DECLINED";
        m.save();
        Player sellerOnline = Bukkit.getPlayer(UUID.fromString(o.openerKey));
        if (sellerOnline != null) sellerOnline.sendMessage("§7[Crown] " + o.buyerName + " declined offer " + o.id
                + " — charter " + o.charterId + " stays yours; nothing moved.");
        return "Offer " + o.id + " declined. Nothing moved; the charter stays with " + o.sellerName + ".";
    }

    /** Withdraw a sale offer (the opener). Nothing moves. */
    public String withdrawSale(Player seller, String offerId) {
        SaleOfferRec o = m.data().saleOfferById(offerId);
        if (o == null) return "No such sale offer.";
        if (!com.argutus.crown.logic.SaleOfferMath.isOpen(o.status)) return "That offer no longer stands (" + o.status.toLowerCase() + ").";
        if (!seller.getUniqueId().toString().equals(o.openerKey)) return "Only the hand that opened an offer withdraws it.";
        o.status = "WITHDRAWN";
        m.save();
        return "Offer " + o.id + " withdrawn. Nothing moved.";
    }

    /** Every offer this player has a hand in: addressed to them (or their faction's treasury), or opened by them. */
    public List<SaleOfferRec> offersVisibleTo(Player p) {
        List<SaleOfferRec> out = new ArrayList<>();
        var pf = m.factions().available() ? m.factions().factionOf(p.getUniqueId()) : null;
        for (SaleOfferRec o : m.data().saleOffers) {
            if (p.getUniqueId().toString().equals(o.openerKey)) { out.add(o); continue; }
            if ("PLAYER".equals(o.buyerKind) && p.getUniqueId().equals(o.buyerPlayer)) { out.add(o); continue; }
            if ("FACTION".equals(o.buyerKind) && pf != null && pf.id().equals(o.buyerFaction) && leaderOf(p, o.buyerFaction)) out.add(o);
        }
        return out;
    }

    /** Open offers awaiting THIS player's answer — the completion/answer set (not their own: self-answer is impossible). */
    public List<SaleOfferRec> offersAwaiting(Player p) {
        List<SaleOfferRec> out = new ArrayList<>();
        for (SaleOfferRec o : offersVisibleTo(p))
            if (com.argutus.crown.logic.SaleOfferMath.isOpen(o.status) && answererRefusal(p, o) == null
                    && !com.argutus.crown.logic.SaleOfferMath.acceptRefused(p.getUniqueId().toString(), o.openerKey))
                out.add(o);
        return out;
    }

    private void transferHolder(CharterRec c, String kind, UUID player, UUID faction, String company) {
        // Factions' veto registry keys on holder identity: retire the old
        // holder's vetoes, then re-register this charter's discoveries
        // under the new holder (rights travel with the instrument).
        m.factions().setCharterActive(c.id, false);
        c.holderKind = kind; c.holderPlayer = player; c.holderFaction = faction; c.holderCompany = company;
        // The buyer paid the seller for the instrument, residual
        // included: the bounty residual now returns to the buyer rail.
        c.bountyFunderKey = "PLAYER".equals(kind) && player != null ? "PLAYER:" + player
                : faction != null ? "FACTION:" + faction : c.bountyFunderKey;
        m.factions().setCharterActive(c.id, true);
        for (DiscoveryRec d : m.data().discoveriesOf(c.id)) registerVeto(c, d);
    }

    public String voidCharter(String charterId) {
        CharterRec c = m.data().charterById(charterId);
        if (c == null) return "No such charter.";
        c.state = "VOIDED";
        returnBountyResidual(c); // no burned money: residual to the funder on close
        // 1.2.8: a voided charter's standing sale offer dies with it.
        SaleOfferRec open = m.data().openOfferFor(c.id);
        if (open != null) open.status = "VOID";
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
                    charter.bountyPaidOut += pay;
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
            // 1.2.9 (code-quality pass): the player's world and chunk
            // are read ONCE per poll cycle — getLocation() allocates a
            // fresh Location per call, and the reads below repeated it
            // per charter. The poll is synchronous; the player cannot
            // move mid-cycle, so the hoisted values are the same ones.
            String worldName = p.getWorld().getName();
            int pcx = p.getLocation().getBlockX() >> 4, pcz = p.getLocation().getBlockZ() >> 4;
            List<CharterRec> mine = new ArrayList<>();
            for (CharterRec c : m.data().charters) {
                if (!CharterMath.charterActive(c.state, now, c.expiryDay)) continue;
                if (!c.world.equals(worldName)) continue;
                if (!holderSide(p, c)) continue;
                if (!CharterMath.regionContains(c.centerCx, c.centerCz, c.radius, pcx, pcz)) continue;
                mine.add(c);
            }
            if (mine.isEmpty()) continue;
            Set<String> found = new HashSet<>(); // anchorKeys found this poll for this player
            queryStructures(p, mine, found);
            if (queryBrokenWorlds.contains(worldName)) locateFallback(p, mine, found);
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
            // 1.2.9 (code-quality pass): one location read for the
            // whole query — it was re-read (and re-allocated) up to
            // five times per structure candidate below.
            Location loc = p.getLocation();
            int pcx = loc.getBlockX() >> 4, pcz = loc.getBlockZ() >> 4;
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
                    double nearX = Math.max(bb.getMinX(), Math.min(loc.getX(), bb.getMaxX()));
                    double nearZ = Math.max(bb.getMinZ(), Math.min(loc.getZ(), bb.getMaxZ()));
                    if (CharterMath.distance(loc.getX(), loc.getZ(), nearX, nearZ) > type.vicinity()) continue;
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
        Location here = p.getLocation(); // 1.2.9: read once for the whole fallback sweep (was re-read per type)
        for (CharterMath.StructureTypeDef type : CharterMath.STRUCTURE_TYPES) {
            if (!CharterMath.typeAllowedIn(type, w.getName())) continue;
            org.bukkit.generator.structure.Structure structure = null;
            for (var s : Registry.STRUCTURE) {
                if (s.getKey() != null && type.matchesRegistryKey(s.getKey().getKey())) { structure = s; break; }
            }
            if (structure == null) continue;
            try {
                StructureSearchResult result = w.locateNearestStructure(here, structure, type.vicinity(), false);
                if (result == null || result.getLocation() == null) continue;
                Location loc = result.getLocation();
                if (CharterMath.distance(here.getX(), here.getZ(), loc.getX(), loc.getZ()) > type.vicinity()) continue;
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
        // 1.2.9 (code-quality pass): the player's world and position
        // are read ONCE for the whole scan — they were re-read (and
        // the location re-allocated) per discovery below. Synchronous
        // call; the player cannot move mid-scan.
        World w = p.getWorld();
        String worldName = w.getName();
        double px = p.getLocation().getX(), pz = p.getLocation().getZ();
        for (DiscoveryRec d : m.data().discoveries) {
            if (!d.major || d.pacified || !HOSTILE_TYPES.contains(d.typeId)) continue;
            if (!spawnerBrokenAnchors.contains(d.anchorKey)) continue;
            CharterRec c = m.data().charterById(d.charterId);
            if (c == null || !holderSide(p, c)) continue;
            if (!d.world.equals(worldName)) continue;
            CharterMath.StructureTypeDef type = CharterMath.typeById(d.typeId);
            if (type == null) continue;
            if (CharterMath.distance(px, pz, d.ax, d.az) > type.vicinity()) continue;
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
                c.bountyPaidOut += pay;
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
        return removeGuest(actor, discoveryId, guest.getUniqueId());
    }

    /**
     * Unname a guest by UUID — the record is the truth, not the
     * session (1.2.6 GUI-flow fix, audit S8). Guests are stored as
     * UUID strings and the detail panel renders them from
     * OfflinePlayer records, but the old removal resolved
     * {@code Bukkit.getPlayer(uuid)} — online only — so unnameing an
     * offline guest silently did nothing. NAMED CHOICE: act on the
     * record, so an offline guest can be unnamed exactly as an online
     * one can.
     */
    public String removeGuest(Player actor, String discoveryId, java.util.UUID guestId) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return "No such discovery.";
        CharterRec c = m.data().charterById(d.charterId);
        if (c == null || !holderSide(actor, c)) return "Only the rights holder unnames guests.";
        boolean removed = d.guests.remove(guestId.toString());
        m.save();
        String name = org.bukkit.Bukkit.getOfflinePlayer(guestId).getName();
        String who = name != null ? name : guestId.toString();
        return removed ? who + " is no longer a guest at " + d.id + "."
                : who + " was not named a guest at " + d.id + ".";
    }

    /**
     * The buyclaim charge if a third party currently holds the find's
     * ground, quoted at the point of action (1.2.6 GUI-flow fix,
     * audit S4) — buyClaim()'s own formula. -1 when nobody claims
     * the ground (buyClaim then refuses without charging).
     */
    public double buyClaimQuote(String discoveryId) {
        DiscoveryRec d = m.data().discoveryById(discoveryId);
        if (d == null) return -1;
        java.util.UUID owner = m.factions().claimOwnerOf(d.claimKey);
        if (owner == null) return -1;
        var ownerInfo = m.factions().byId(owner);
        return CharterMath.claimPrice(ownerInfo == null ? 20 : ownerInfo.claimCount(),
                cfg("charters.claim-tier1", 25), cfg("charters.claim-tier2", 40), cfg("charters.claim-tier3", 50));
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
            // 1.2.9 (code-quality pass, named fix): the make-whole
            // refund is CHECKED — if it fails, the payer is down the
            // cost with no claim to show for it, so it is logged at
            // SEVERE and named; "nothing moved" is only spoken when
            // it is true.
            if (!m.factions().treasuryDeposit(payerFaction, cost)) {
                m.plugin().getLogger().severe("Claim buyout over discovery " + d.id + ": the claim transfer failed AND the refund of "
                        + cost + " to " + m.nameOf(payerFaction) + " also failed — the cost is stranded out of that treasury; staff must restore it by hand.");
                return "The claim transfer failed at the Factions level, and the refund of " + (int) cost
                        + " did not land either — it is logged for staff to restore to your treasury.";
            }
            return "The claim transfer failed at the Factions level — nothing moved.";
        }
        // 1.2.9 (code-quality pass, named fix): the owner's payment
        // is CHECKED. The claim has already moved at this point, so a
        // failed payment is reversed whole (claim back, payer
        // refunded); if the reversal itself fails, the stranded
        // amount is logged at SEVERE and named for staff to settle.
        if (!m.factions().treasuryDeposit(owner, cost)) {
            boolean claimBack = m.factions().transferClaim(d.claimKey, payerFaction, owner);
            boolean refunded = claimBack && m.factions().treasuryDeposit(payerFaction, cost);
            if (refunded) return "The payment rail to " + m.nameOf(owner) + " failed — the buyout was reversed whole; nothing moved.";
            m.plugin().getLogger().severe("Claim buyout over discovery " + d.id + ": paying " + m.nameOf(owner) + " " + cost
                    + " failed after the claim had transferred to " + m.nameOf(payerFaction)
                    + (claimBack ? ", and refunding the payer also failed" : ", and transferring the claim back also failed")
                    + " — staff must settle " + cost + " by hand.");
            return "The payment rail to " + m.nameOf(owner) + " failed mid-buyout and the reversal did not complete — "
                    + (int) cost + " is logged for staff to settle by hand.";
        }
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
                c.bountyPaidOut += pay;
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

    /**
     * No burned money (Tyler 2026-12-11): on charter close (void, or
     * expiry past grace) the unspent bounty residual — fees in minus
     * bounties/rebates paid under this charter, capped by the fund —
     * returns to the funder rail recorded at issue/renewal/transfer.
     * A failed credit queues a pending payout; the fund is debited
     * exactly what the funder (or the queue) is credited. Old-save
     * charters carry no accounting and return nothing.
     */
    public void returnBountyResidual(CharterRec c) {
        if (c == null || c.bountyResidualReturned) return;
        double residual = CharterMath.bountyResidual(c.bountyFeesIn, c.bountyPaidOut, m.data().bountyFund);
        c.bountyResidualReturned = true;
        if (residual <= 0) return;
        String key = c.bountyFunderKey == null ? "" : c.bountyFunderKey;
        boolean paid = false;
        String kind = "", target = "";
        try {
            if (key.startsWith("FACTION:")) {
                kind = "TREASURY"; target = key.substring(8);
                paid = m.factions().treasuryDeposit(UUID.fromString(target), residual);
            } else if (key.startsWith("PLAYER:")) {
                kind = "PLAYER"; target = key.substring(7);
                paid = payPlayer(UUID.fromString(target), residual);
            }
        } catch (IllegalArgumentException ignored) { paid = false; }
        if (!paid && !kind.isEmpty())
            m.queuePendingPayout(kind, target, residual, "bounty-fund residual of charter " + c.id);
        if (paid || !kind.isEmpty()) {
            m.data().bountyFund -= residual;
            m.core().annals("CHARTER", "Charter " + c.id + " closes: its unspent bounty residual ("
                    + (int) residual + ") returns to its funder" + (paid ? "." : " (queued)."));
        } else {
            // No funder rail on record: the residual stays in the fund
            // (named, not burned) and the close is logged for staff.
            m.plugin().getLogger().warning("Charter " + c.id + " bounty residual " + residual
                    + " has no funder rail on record — left in the Frontier Bounty Fund.");
        }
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
                returnBountyResidual(c); // close: residual to the funder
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
