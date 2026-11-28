package com.argutus.crown.hook;

import com.argutus.crown.logic.ExhaustionMath;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Tolerant reflective reads of the Phase 10 siblings (softdepends, the
 * house pattern — every read degrades to "no data", never an error):
 *
 *  - ArgutusBlockades#blockadePressureOf(String) — §B6's served number
 *    for the exhaustion blockade term (0..1; -1/absent = no pressure).
 *  - ArgutusLetters#declarationBonus(String) — the §L7.2 verdict for a
 *    letter-borne declaration; the letter for a war pair is found in
 *    Letters' own records (LetterRec.warPair + firstDeclaration),
 *    Letters computes the verdict, Crown consumes it (§C3).
 *  - ArgutusArtifacts manager#fireCrownEvent("ENTHRONED", rec, ...) —
 *    Crown's succession/coronation moment is the CALLER for Artifacts'
 *    mapped REGALIA_ENTHRONED class (A5.1b): on a succession, every
 *    REGALIA artifact bound to the faction is enthroned with its new
 *    ruler, and Artifacts files the Crown event back through Crown's
 *    own append API.
 */
public final class SiblingHooks {
    private final Logger logger;

    private boolean blockadesTried;
    private Object blockadesPlugin;
    private Method blockadePressureMethod;

    private boolean lettersTried;
    private Object lettersPlugin, lettersManager, lettersData;
    private Method declarationBonusMethod;

    private boolean artifactsTried;
    private Object artifactsManager;
    private Method fireCrownEventMethod;

    public SiblingHooks(Logger logger) { this.logger = logger; }

    // ---------------------------------------------------------- Blockades

    /** Blockade pressure on a faction, 0..1. Absent plugin / no data / any failure = 0 (accrual never breaks). */
    public double blockadePressureOf(UUID factionId) {
        if (factionId == null) return 0;
        if (!blockadesTried) {
            blockadesTried = true;
            try {
                Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusBlockades");
                if (p != null) {
                    blockadePressureMethod = p.getClass().getMethod("blockadePressureOf", String.class);
                    blockadesPlugin = p;
                    logger.info("ArgutusBlockades hooked - the exhaustion blockade term is live (§B6).");
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                logger.info("ArgutusBlockades pressure seam unavailable (" + e.getMessage() + ") - blockade term reads 0.");
            }
        }
        if (blockadePressureMethod == null) return 0;
        try {
            Object v = blockadePressureMethod.invoke(blockadesPlugin, factionId.toString());
            if (v instanceof Number n) {
                double d = n.doubleValue();
                return d < 0 ? 0 : Math.min(1, d); // -1 = no data (B6 contract) -> no pressure
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return 0;
    }

    // ---------------------------------------------------------- Letters

    /**
     * The §L7.2 verdict for the letter that opened the war declarer ->
     * defender, or the EMPTY package when Letters is absent, no letter
     * opened this war, or the letter rode a guaranteed channel (R61 —
     * Letters' own verdict says so; Crown never second-guesses it).
     */
    public ExhaustionMath.DeclarationVerdict declarationVerdictFor(UUID declarer, UUID defender) {
        if (declarer == null || defender == null) return ExhaustionMath.DeclarationVerdict.EMPTY;
        if (!lettersTried) {
            lettersTried = true;
            try {
                Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusLetters");
                if (p != null) {
                    declarationBonusMethod = p.getClass().getMethod("declarationBonus", String.class);
                    lettersPlugin = p;
                    lettersManager = p.getClass().getMethod("manager").invoke(p);
                    lettersData = lettersManager.getClass().getMethod("data").invoke(lettersManager);
                    logger.info("ArgutusLetters hooked - Crown consumes declarationBonus verdicts (§L7.2).");
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                logger.info("ArgutusLetters verdict seam unavailable (" + e.getMessage() + ") - no declaration modifier.");
                declarationBonusMethod = null;
            }
        }
        if (declarationBonusMethod == null || lettersData == null) return ExhaustionMath.DeclarationVerdict.EMPTY;
        try {
            String letterId = findDeclarationLetter(declarer, defender);
            if (letterId == null) return ExhaustionMath.DeclarationVerdict.EMPTY;
            Object v = declarationBonusMethod.invoke(lettersPlugin, letterId);
            return ExhaustionMath.parseDeclarationBonus(v == null ? null : String.valueOf(v));
        } catch (ReflectiveOperationException | RuntimeException e) { return ExhaustionMath.DeclarationVerdict.EMPTY; }
    }

    /** Find the delivered first-declaration letter for a war pair in Letters' records (tolerant field reads). */
    private String findDeclarationLetter(UUID declarer, UUID defender) {
        try {
            Object records = fieldValue(lettersData, "records");
            if (records == null) records = fieldValue(lettersData, "letters");
            if (!(records instanceof Iterable<?> it)) return null;
            String pair = declarer + ">" + defender;
            String fallback = null;
            for (Object rec : it) {
                if (rec == null) continue;
                Object wp = fieldValue(rec, "warPair");
                if (!pair.equals(wp)) continue;
                Object delivered = fieldValue(rec, "deliveredMillis");
                if (delivered instanceof Number n && n.longValue() <= 0) continue;
                Object id = fieldValue(rec, "id");
                if (id == null) continue;
                if (Boolean.TRUE.equals(fieldValue(rec, "firstDeclaration"))) return String.valueOf(id);
                if (fallback == null) fallback = String.valueOf(id);
            }
            return fallback;
        } catch (RuntimeException e) { return null; }
    }

    // ---------------------------------------------------------- Artifacts

    /**
     * The coronation call: on a succession (or a United Kingdom
     * proclamation), notify Artifacts that the faction's REGALIA is
     * enthroned with the new ruler. Tolerant: no Artifacts, no regalia,
     * or an unreadable store = nothing happens, silently.
     */
    public void notifyRegaliaEnthroned(UUID factionId, String context) {
        if (factionId == null) return;
        if (!artifactsTried) {
            artifactsTried = true;
            try {
                Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusArtifacts");
                if (p != null) {
                    artifactsManager = p.getClass().getMethod("manager").invoke(p);
                    fireCrownEventMethod = artifactsManager.getClass().getMethod("fireCrownEvent",
                            String.class, Class.forName("com.argutus.artifacts.model.ArtifactRec"),
                            UUID.class, String.class);
                    logger.info("ArgutusArtifacts hooked - Crown successions call REGALIA_ENTHRONED.");
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                logger.info("ArgutusArtifacts enthronement seam unavailable (" + e.getMessage() + ").");
                fireCrownEventMethod = null;
            }
        }
        if (fireCrownEventMethod == null) return;
        try {
            Object data = artifactsManager.getClass().getMethod("data").invoke(artifactsManager);
            Object records = fieldValue(data, "artifacts");
            if (records == null) records = fieldValue(data, "records");
            Iterable<?> it = records instanceof Iterable<?> i ? i
                    : records instanceof java.util.Map<?, ?> m ? m.values() : null;
            if (it == null) return;
            for (Object rec : it) {
                if (rec == null) continue;
                if (!"REGALIA".equals(fieldValue(rec, "clazz"))) continue;
                if (!factionId.toString().equals(String.valueOf(fieldValue(rec, "boundId")))) continue;
                fireCrownEventMethod.invoke(artifactsManager, "ENTHRONED", rec, factionId, context);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
    }

    private static Object fieldValue(Object target, String name) {
        if (target == null) return null;
        try {
            Field f = target.getClass().getField(name);
            return f.get(target);
        } catch (ReflectiveOperationException e) { return null; }
    }
}
