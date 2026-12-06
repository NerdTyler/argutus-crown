package com.argutus.crown.logic;

import java.util.List;

/**
 * Mission trees for ArgutusCrown (SPEC §C6). SHORT (5-8 nodes),
 * government-flavored, OPTIONAL, REWARD-ONLY. Missions never gate core
 * systems and never require the leader's personal labor — every
 * condition is a faction-level fact the faction reaches by existing
 * and growing (the zero-build guarantee): claims held, treasury
 * balance, citizens, members, temples, subjects, cores, legitimacy,
 * prestige, age in days. NPC factions run their trees through their
 * Directors as growth steering and gazette flavor.
 *
 * <p>One tree per government plus the shared "statehood" starter tree,
 * which teaches the game by rewarding what the player was going to do
 * anyway: found -&gt; charter -&gt; first town -&gt; treasury -&gt;
 * roads/claims -&gt; standing.
 *
 * <p>Reward kinds: TREASURY (a one-time money boon), PRESTIGE,
 * LEGITIMACY (paid ONLY as a legitimacy-ledger event delta, SPEC §C4 —
 * never a stored-score write), CHIP (a diplomatic claim chip, SPEC
 * §C2), MONUMENT (a monument grant; amount 0 — the monument IS the
 * reward). Every other reward carries a positive amount.
 */
public final class MissionTrees {
    private MissionTrees() {}

    /** One mission node: a faction-level condition and its one-time reward. */
    public record Node(String id, String name, String condition, double target,
                       String rewardKind, double rewardAmount, String rewardText) {}

    /** A named mission tree: an ordered list of 5-8 nodes. */
    public record Tree(String id, String name, List<Node> nodes) {}

    private static Node node(String id, String name, String condition, double target,
                             String rewardKind, double rewardAmount, String rewardText) {
        return new Node(id, name, condition, target, rewardKind, rewardAmount, rewardText);
    }

    /** The shared starter tree every faction begins with, whatever its government. */
    public static Tree statehood() {
        return new Tree("statehood", "Statehood", List.of(
                node("found", "Raise the Banner", "CLAIMS", 1, "TREASURY", 100, "+100 treasury seed grant"),
                node("charter", "Sign the Charter", "MEMBERS", 2, "PRESTIGE", 10, "+10 prestige"),
                node("first_town", "First Town", "CITIZENS", 5, "TREASURY", 150, "+150 treasury town grant"),
                node("treasury", "Full Coffers", "TREASURY", 500, "PRESTIGE", 15, "+15 prestige"),
                node("roads", "Roads of Claim", "CLAIMS", 8, "CHIP", 1, "a diplomatic claim chip"),
                node("standing", "A Name Respected", "LEGITIMACY", 55, "MONUMENT", 0, "a founding monument")
        ));
    }

    private static Tree republic() {
        return new Tree("republic", "The Republic Endures", List.of(
                node("suffrage", "Broaden the Franchise", "MEMBERS", 4, "PRESTIGE", 10, "+10 prestige"),
                node("census", "The Great Census", "CITIZENS", 20, "TREASURY", 200, "+200 treasury census grant"),
                node("provinces", "Provinces of the Republic", "CLAIMS", 12, "CHIP", 1, "a diplomatic claim chip"),
                node("mandate", "Mandate of the People", "LEGITIMACY", 60, "PRESTIGE", 20, "+20 prestige"),
                node("forum", "Raise the Forum", "CITIZENS", 10, "MONUMENT", 0, "a forum monument")
        ));
    }

    private static Tree monarchy() {
        return new Tree("monarchy", "The Crown Endures", List.of(
                node("coronation", "Crown and Oath", "AGE_DAYS", 7, "PRESTIGE", 10, "+10 prestige"),
                node("court", "A Court in Session", "MEMBERS", 5, "TREASURY", 150, "+150 treasury court grant"),
                node("demesne", "The Royal Demesne", "CORES", 2, "CHIP", 1, "a diplomatic claim chip"),
                node("heir", "An Heir Secured", "LEGITIMACY", 65, "PRESTIGE", 20, "+20 prestige"),
                node("crownlands", "The Crownlands", "CLAIMS", 12, "MONUMENT", 0, "a crownlands monument")
        ));
    }

    private static Tree collective() {
        return new Tree("collective", "From Each, To Each", List.of(
                node("commune", "Found the Commune", "MEMBERS", 4, "TREASURY", 100, "+100 treasury commune grant"),
                node("granary", "The Common Granary", "TREASURY", 400, "TREASURY", 150, "+150 treasury granary grant"),
                node("brigades", "Work Brigades", "CITIZENS", 15, "PRESTIGE", 10, "+10 prestige"),
                node("solidarity", "Solidarity Forever", "LEGITIMACY", 60, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("federation", "Federation of Communes", "CLAIMS", 10, "CHIP", 1, "a diplomatic claim chip")
        ));
    }

    private static Tree theocracy() {
        return new Tree("theocracy", "The Faith Ascendant", List.of(
                node("consecration", "Consecrate the Seat", "TEMPLES", 1, "PRESTIGE", 10, "+10 prestige"),
                node("pilgrims", "The Pilgrim Road", "CITIZENS", 10, "TREASURY", 150, "+150 treasury pilgrim tithe"),
                node("diocese", "Raise a Diocese", "TEMPLES", 3, "CHIP", 1, "a diplomatic claim chip"),
                node("orthodoxy", "One True Doctrine", "LEGITIMACY", 65, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("holy_land", "The Holy Land", "CORES", 3, "MONUMENT", 0, "a holy land monument")
        ));
    }

    private static Tree technocracy() {
        return new Tree("technocracy", "Rule by Reason", List.of(
                node("institute", "Charter the Institute", "MEMBERS", 4, "TREASURY", 150, "+150 treasury research grant"),
                node("survey", "The Grand Survey", "CLAIMS", 8, "CHIP", 1, "a diplomatic claim chip"),
                node("bureau", "A Rational Bureau", "CITIZENS", 15, "PRESTIGE", 10, "+10 prestige"),
                node("merit", "Rule by Merit", "LEGITIMACY", 60, "PRESTIGE", 20, "+20 prestige"),
                node("grid", "The Planned Grid", "CORES", 2, "MONUMENT", 0, "a grid monument")
        ));
    }

    private static Tree oligarchy() {
        return new Tree("oligarchy", "The Golden Circle", List.of(
                node("great_houses", "Charter the Great Houses", "MEMBERS", 4, "PRESTIGE", 10, "+10 prestige"),
                node("ledger", "The Golden Ledger", "TREASURY", 1000, "TREASURY", 250, "+250 treasury ledger dividend"),
                node("consortium", "Form the Consortium", "CITIZENS", 12, "TREASURY", 200, "+200 treasury consortium grant"),
                node("monopoly", "A Granted Monopoly", "CLAIMS", 10, "CHIP", 1, "a diplomatic claim chip"),
                node("exchange", "The Grand Exchange", "PRESTIGE", 40, "MONUMENT", 0, "an exchange monument")
        ));
    }

    private static Tree feudal() {
        return new Tree("feudal", "Oaths and Fiefs", List.of(
                node("oaths", "Swear the Oaths", "MEMBERS", 4, "PRESTIGE", 10, "+10 prestige"),
                node("fiefs", "Grant the First Fiefs", "SUBJECTS", 1, "CHIP", 1, "a diplomatic claim chip"),
                node("manor", "Raise the Manor", "CITIZENS", 10, "TREASURY", 150, "+150 treasury manor grant"),
                node("levy", "The Faithful Levy", "LEGITIMACY", 55, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("high_seat", "The High Seat", "CORES", 2, "MONUMENT", 0, "a high seat monument")
        ));
    }

    private static Tree fascist() {
        return new Tree("fascist", "The Nation Awakened", List.of(
                node("movement", "The Movement Gathers", "MEMBERS", 5, "PRESTIGE", 10, "+10 prestige"),
                node("rally", "The Great Rally", "CITIZENS", 12, "PRESTIGE", 15, "+15 prestige"),
                node("autarky", "Autarky Achieved", "TREASURY", 600, "TREASURY", 200, "+200 treasury autarky grant"),
                node("cult", "Cult of the Nation", "LEGITIMACY", 60, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("heartland", "The Heartland Secured", "CORES", 3, "MONUMENT", 0, "a heartland monument")
        ));
    }

    private static Tree junta() {
        return new Tree("junta", "The Council Rules", List.of(
                node("seizure", "The Council Seizes the State", "AGE_DAYS", 3, "PRESTIGE", 10, "+10 prestige"),
                node("garrison_state", "The Garrison State", "CLAIMS", 6, "TREASURY", 150, "+150 treasury garrison grant"),
                node("officers", "The Officer Corps", "MEMBERS", 6, "PRESTIGE", 15, "+15 prestige"),
                node("order", "Order Restored", "LEGITIMACY", 55, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("command", "Supreme Command", "SUBJECTS", 1, "CHIP", 1, "a diplomatic claim chip")
        ));
    }

    private static Tree warband() {
        return new Tree("warband", "The Warhost Rides", List.of(
                node("warhost", "Raise the Warhost", "MEMBERS", 5, "TREASURY", 100, "+100 treasury war chest"),
                node("spoils", "Spoils of the Raid", "TREASURY", 400, "PRESTIGE", 10, "+10 prestige"),
                node("tribute", "Tribute Flows In", "SUBJECTS", 1, "TREASURY", 200, "+200 treasury tribute windfall"),
                node("legend", "A Name Feared", "PRESTIGE", 40, "CHIP", 1, "a diplomatic claim chip"),
                node("hall", "The Mead Hall", "CITIZENS", 10, "MONUMENT", 0, "a mead hall monument")
        ));
    }

    private static Tree anarchist() {
        return new Tree("anarchist", "The Free Territory", List.of(
                node("assembly", "The First Assembly", "MEMBERS", 3, "PRESTIGE", 10, "+10 prestige"),
                node("mutual_aid", "Mutual Aid Networks", "CITIZENS", 8, "TREASURY", 100, "+100 treasury mutual aid fund"),
                node("commons", "Hold the Commons", "CLAIMS", 6, "CHIP", 1, "a diplomatic claim chip"),
                node("no_kings", "No Kings, No Masters", "LEGITIMACY", 50, "LEGITIMACY", 5, "+5 legitimacy (ledger event)"),
                node("free_territory", "The Free Territory", "CORES", 2, "MONUMENT", 0, "a free territory monument")
        ));
    }

    /** Every tree: the shared statehood tree first, then one per government id. */
    public static List<Tree> allTrees() {
        return List.of(statehood(), republic(), monarchy(), collective(), theocracy(), technocracy(),
                oligarchy(), feudal(), fascist(), junta(), warband(), anarchist());
    }

    /**
     * The mission tree for a government id (case-insensitive). Unknown
     * or null ids fall back to the shared statehood tree — never null,
     * so a faction with an unrecognized government still gets the
     * starter tree that teaches the game.
     */
    public static Tree treeFor(String governmentId) {
        if (governmentId == null) return statehood();
        return switch (governmentId.toLowerCase()) {
            case "republic" -> republic();
            case "monarchy" -> monarchy();
            case "collective" -> collective();
            case "theocracy" -> theocracy();
            case "technocracy" -> technocracy();
            case "oligarchy" -> oligarchy();
            case "feudal" -> feudal();
            case "fascist" -> fascist();
            case "junta" -> junta();
            case "warband" -> warband();
            case "anarchist" -> anarchist();
            default -> statehood();
        };
    }
}
