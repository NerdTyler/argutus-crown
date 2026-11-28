package com.argutus.crown.logic;

import java.util.Map;
import java.util.Set;

/**
 * The priced legitimacy EVENT CLASSES of Crown's ledger (§C4) — the
 * classes sibling plugins may file through Crown's public append API
 * (recordLegitimacyEvent). Crown PRICES every class in its own config
 * (the triumph-band doctrine: Factions files TRADITION_REPUDIATED,
 * Artifacts files its closed A5.1b set, Companies' sovereign default
 * lands as SOVEREIGN_DEFAULT, a charter's first major discovery as
 * DISCOVERY); the filer supplies only the class and context. There is
 * still NO path that adds a legitimacy VALUE from outside: an unknown
 * class is refused, and the sized Schemes path (fileLegitimacyEvent)
 * is a separate, ledger-internal door.
 *
 * Defaults below are DESIGN DEFAULTS in the triumph band's scale
 * (victory +6 / defeat −5 in Crown's config) — config overrides win.
 */
public final class LegitimacyEvents {
    private LegitimacyEvents() {}

    public static final Map<String, Double> DEFAULT_DELTAS = Map.of(
            "TRADITION_REPUDIATED", -6.0,
            "REGALIA_ENTHRONED", 4.0,
            "REGALIA_CAPTURED", 5.0,
            "REGALIA_RECOVERED", 3.0,
            "RELIC_ENSHRINED", 3.0,
            "REGALIA_DESTROYED", -6.0,
            "SOVEREIGN_DEFAULT", -8.0,
            "DISCOVERY", 2.0);

    public static final Set<String> KNOWN_CLASSES = DEFAULT_DELTAS.keySet();

    public static boolean known(String eventClass) {
        return eventClass != null && KNOWN_CLASSES.contains(eventClass.toUpperCase());
    }

    /** Crown's price for a class: config override (legitimacy.event.<CLASS>) else the design default; NaN when unknown. */
    public static double price(String eventClass, Map<String, Double> configOverrides) {
        if (eventClass == null) return Double.NaN;
        String key = eventClass.toUpperCase();
        if (configOverrides != null && configOverrides.containsKey(key)) return configOverrides.get(key);
        Double d = DEFAULT_DELTAS.get(key);
        return d == null ? Double.NaN : d;
    }

    /**
     * Parse one structured Companies sovereign-default event line
     * ("CROWN_EVENT|type=sovereign_default|faction=<name>|detail=<text>")
     * — the house theater pattern (§18.8): Companies emits, Crown's
     * layer consumes into the legitimacy ledger. Returns
     * {factionName, detail} or null when the line is not a Crown
     * sovereign-default event. COMPANY_EVENT lines are Justice's
     * pattern, not Crown's, and never parse here.
     */
    public static String[] parseCrownEventLine(String line) {
        if (line == null || !line.startsWith("CROWN_EVENT|")) return null;
        String type = null, faction = null, detail = "";
        for (String part : line.split("\\|")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            switch (k) {
                case "type" -> type = v;
                case "faction" -> faction = v;
                case "detail" -> detail = v;
                default -> { }
            }
        }
        if (!"sovereign_default".equals(type) || faction == null || faction.isBlank()) return null;
        return new String[]{faction, detail};
    }
}
