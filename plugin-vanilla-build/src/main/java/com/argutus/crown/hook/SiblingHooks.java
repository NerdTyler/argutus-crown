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

    // 1.2.1 (HIGH-1): per-seam discipline - *Tried latches ONLY on
    // success or a genuine failure against an enabled target;
    // absent / not-enabled / manager-null (null-seams included) never
    // latch and are re-attempted at use time / by the retry driver.
    private boolean blockadesTried, blockadesFailed;
    private Object blockadesPlugin;
    private Method blockadePressureMethod;

    private boolean lettersTried, lettersFailed;
    private Object lettersPlugin, lettersManager, lettersData;
    private Method declarationBonusMethod;

    private boolean artifactsTried, artifactsFailed;
    private Object artifactsManager;
    private Method fireCrownEventMethod;

    // ------------------------------------------------ RetryableHook seam adapters (driver)
    private RetryableHook seam(String name, java.util.function.BooleanSupplier attempt,
                               java.util.function.BooleanSupplier connected,
                               java.util.function.BooleanSupplier failed) {
        return new RetryableHook() {
            @Override public String hookName() { return name; }
            @Override public boolean attemptConnect() { return attempt.getAsBoolean(); }
            @Override public boolean isConnected() { return connected.getAsBoolean(); }
            @Override public boolean isHardFailed() { return failed.getAsBoolean(); }
        };
    }
    public RetryableHook blockadesHook() { return seam("ArgutusBlockades", this::ensureBlockades, () -> blockadePressureMethod != null, () -> blockadesFailed); }
    public RetryableHook lettersHook() { return seam("ArgutusLetters", this::ensureLetters, () -> declarationBonusMethod != null && lettersData != null, () -> lettersFailed); }
    public RetryableHook artifactsHook() { return seam("ArgutusArtifacts", this::ensureArtifacts, () -> fireCrownEventMethod != null, () -> artifactsFailed); }

    public SiblingHooks(Logger logger) { this.logger = logger; }

    // ---------------------------------------------------------- Blockades

    /** Probe the Blockades seam; true when connected. Transients never latch. */
    public boolean ensureBlockades() {
        if (blockadesTried) return blockadePressureMethod != null;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusBlockades");
            if (p == null || !p.isEnabled()) return false; // transient: retry later
            blockadesTried = true;
            blockadePressureMethod = p.getClass().getMethod("blockadePressureOf", String.class);
            blockadesPlugin = p;
            logger.info("ArgutusBlockades hooked - the exhaustion blockade term is live (§B6).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            blockadesTried = true; blockadesFailed = true;
            logger.info("ArgutusBlockades pressure seam unavailable (" + e.getMessage() + ") - blockade term reads 0.");
            return false;
        }
    }

    /** Blockade pressure on a faction, 0..1. Absent plugin / no data / any failure = 0 (accrual never breaks). */
    public double blockadePressureOf(UUID factionId) {
        if (factionId == null) return 0;
        if (!ensureBlockades()) return 0;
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
        if (!ensureLetters()) return ExhaustionMath.DeclarationVerdict.EMPTY;
        try {
            String letterId = findDeclarationLetter(declarer, defender);
            if (letterId == null) return ExhaustionMath.DeclarationVerdict.EMPTY;
            Object v = declarationBonusMethod.invoke(lettersPlugin, letterId);
            return ExhaustionMath.parseDeclarationBonus(v == null ? null : String.valueOf(v));
        } catch (ReflectiveOperationException | RuntimeException e) { return ExhaustionMath.DeclarationVerdict.EMPTY; }
    }

    /** Probe the Letters seam; true when connected. Absent / not-enabled /
     *  manager-null / data-null are transients and never latch (null-seam). */
    public boolean ensureLetters() {
        if (lettersTried) return declarationBonusMethod != null && lettersData != null;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusLetters");
            if (p == null || !p.isEnabled()) return false; // transient
            declarationBonusMethod = p.getClass().getMethod("declarationBonus", String.class);
            lettersPlugin = p;
            lettersManager = p.getClass().getMethod("manager").invoke(p);
            if (lettersManager == null) { declarationBonusMethod = null; return false; } // transient null-seam
            lettersData = lettersManager.getClass().getMethod("data").invoke(lettersManager);
            if (lettersData == null) { declarationBonusMethod = null; return false; } // transient null-seam
            lettersTried = true;
            logger.info("ArgutusLetters hooked - Crown consumes declarationBonus verdicts (§L7.2).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            lettersTried = true; lettersFailed = true;
            logger.info("ArgutusLetters verdict seam unavailable (" + e.getMessage() + ") - no declaration modifier.");
            declarationBonusMethod = null;
            return false;
        }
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
    /** Probe the Artifacts seam; true when connected. Absent / not-enabled /
     *  manager-null are transients and never latch (null-seam). */
    public boolean ensureArtifacts() {
        if (artifactsTried) return fireCrownEventMethod != null;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusArtifacts");
            if (p == null || !p.isEnabled()) return false; // transient
            Object mgr = p.getClass().getMethod("manager").invoke(p);
            if (mgr == null) return false; // transient null-seam
            artifactsManager = mgr;
            fireCrownEventMethod = artifactsManager.getClass().getMethod("fireCrownEvent",
                    String.class, Class.forName("com.argutus.artifacts.model.ArtifactRec"),
                    UUID.class, String.class);
            artifactsTried = true;
            logger.info("ArgutusArtifacts hooked - Crown successions call REGALIA_ENTHRONED.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            artifactsTried = true; artifactsFailed = true;
            logger.info("ArgutusArtifacts enthronement seam unavailable (" + e.getMessage() + ").");
            fireCrownEventMethod = null;
            return false;
        }
    }

    public void notifyRegaliaEnthroned(UUID factionId, String context) {
        if (factionId == null) return;
        if (!ensureArtifacts()) return;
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
