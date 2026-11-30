package com.argutus.crown.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * §C7 trace: this hook renders the map-mode layers §C7 specifies.
 * BlueMap marker hook for Crown's map layers. Reflective hook into the
 * BlueMap Bukkit API (de.bluecolored.bluemap.api) - no compile-time
 * dependency. One MarkerSet per Crown mode (political, estimated, ...) so
 * web viewers can toggle each layer independently, with one POI marker per
 * MarkerSpec. Crown's sets live under the "argutuscrown:" key prefix so
 * refresh can remove stale ones without touching other plugins' sets.
 *
 * If the BlueMap API shape differs or BlueMap is absent, the hook disables
 * itself with a single warning and the rest of the plugin is unaffected.
 */
public final class BlueMapHook implements RetryableHook {

    /** One POI marker: stable id, display label, and position (y used as given). */
    public record MarkerSpec(String id, String label, double x, double y, double z) {}

    /**
     * One filled territory rectangle (the political layer): a chunk-sized
     * rect in world XZ, filled with the owning faction's colour. lineRgb
     * < 0 means "border in the fill colour"; subjects get their overlord's
     * colour as the border — the relationship is visible at a glance.
     */
    public record ShapeSpec(String id, String label, double x1, double z1, double x2, double z2,
                            int rgb, int lineRgb, double fillAlpha) {}

    private static final String SET_KEY_PREFIX = "argutuscrown:";

    private final Logger logger;
    private boolean resolved;
    private boolean ok, hardFailed;
    private boolean transientLogged;
    private Object blueMapApi;
    private Method getWorldsMethod;
    private Method worldGetMapsMethod;
    private Method mapGetMarkerSetsMethod;
    private Method markerSetGetMarkersMethod;
    private Constructor<?> markerSetCtor;
    private Constructor<?> poiMarkerCtor;
    private Constructor<?> vector3dCtor;
    // Shape (territory) support resolves lazily and separately: a shape-API
    // mismatch must never take the POI layers down with it, or vice versa.
    private boolean shapeResolved;
    private boolean shapeOk;
    private Method shapeCreateRect;
    private Constructor<?> shapeCtor;
    private Constructor<?> vector2dCtor;
    private Constructor<?> shapeMarkerCtor;
    private boolean shapeMarkerNeedsY;   // BlueMap 5.x: ShapeMarker(String, Shape, float y)
    private Constructor<?> colorCtorRgbAlpha;  // Color(int rgb, float alpha) — BlueMap 5.x
    private Constructor<?> colorCtorComponents; // Color(int r, int g, int b, float alpha)
    private Constructor<?> colorCtorInt;        // Color(int)
    private Method shapeMarkerSetFill;
    private Method shapeMarkerSetLine;

    public BlueMapHook(Logger logger) {
        this.logger = logger;
    }

    private boolean resolve() {
        if (resolved) {
            return ok;
        }
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("BlueMap");
            // 1.2.1 (HIGH-1): absent / not-yet-enabled is TRANSIENT and
            // never latches (the existing API-not-ready branch below
            // already had this discipline; plugin absence now does too).
            if (plugin == null || !plugin.isEnabled()) {
                if (!transientLogged) { transientLogged = true;
                    logger.info("BlueMap not present/enabled yet - Crown map layers retry on refresh."); }
                return false;
            }
            resolved = true;
            Class<?> apiClass = Class.forName("de.bluecolored.bluemap.api.BlueMapAPI");
            Method getInstance = apiClass.getMethod("getInstance");
            Object optional = getInstance.invoke(null);
            if (optional instanceof java.util.Optional<?> opt && opt.isPresent()) {
                blueMapApi = opt.get();
            } else {
                logger.info("BlueMap API not ready yet - Crown map layers will retry on refresh.");
                resolved = false; // BlueMap enables async; allow a later retry
                return false;
            }
            getWorldsMethod = apiClass.getMethod("getWorlds");
            Class<?> worldClass = Class.forName("de.bluecolored.bluemap.api.BlueMapWorld");
            worldGetMapsMethod = worldClass.getMethod("getMaps");
            Class<?> mapClass = Class.forName("de.bluecolored.bluemap.api.BlueMapMap");
            mapGetMarkerSetsMethod = mapClass.getMethod("getMarkerSets");
            Class<?> markerSetClass = Class.forName("de.bluecolored.bluemap.api.markers.MarkerSet");
            markerSetCtor = markerSetClass.getConstructor(String.class);
            markerSetGetMarkersMethod = markerSetClass.getMethod("getMarkers");
            Class<?> poiClass = Class.forName("de.bluecolored.bluemap.api.markers.POIMarker");
            Class<?> vectorClass = Class.forName("com.flowpowered.math.vector.Vector3d");
            vector3dCtor = vectorClass.getConstructor(double.class, double.class, double.class);
            poiMarkerCtor = poiClass.getConstructor(String.class, vectorClass);
            ok = true;
            logger.info("BlueMap hooked - Crown map layers live.");
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("BlueMap hook failed (" + e.getMessage() + ") - Crown map layers off.");
            ok = false; hardFailed = true;
            return false;
        }
    }

    public boolean available() {
        return resolve();
    }
    @Override public String hookName() { return "BlueMap"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return hardFailed; }

    /**
     * Rebuild Crown's marker sets from the given per-mode specs. Main thread
     * only - no async work here. Sets for modes absent from the input are
     * removed; sets belonging to other plugins are left untouched.
     */
    @SuppressWarnings("unchecked")
    public synchronized void refresh(Map<String, List<MarkerSpec>> setsByMode) {
        if (!resolve()) {
            return;
        }
        try {
            Set<String> wantedKeys = new HashSet<>();
            for (String mode : setsByMode.keySet()) {
                wantedKeys.add(SET_KEY_PREFIX + mode);
            }
            Collection<?> worlds = (Collection<?>) getWorldsMethod.invoke(blueMapApi);
            for (Object world : worlds) {
                Collection<?> maps = (Collection<?>) worldGetMapsMethod.invoke(world);
                for (Object map : maps) {
                    Map<String, Object> sets = (Map<String, Object>) mapGetMarkerSetsMethod.invoke(map);
                    // Drop Crown sets whose mode is gone; never touch other keys.
                    sets.keySet().removeIf(k -> k.startsWith(SET_KEY_PREFIX) && !wantedKeys.contains(k));
                    for (Map.Entry<String, List<MarkerSpec>> entry : setsByMode.entrySet()) {
                        String mode = entry.getKey();
                        Object markerSet = markerSetCtor.newInstance("Crown — " + mode);
                        applySetOptions(markerSet, mode);
                        Map<String, Object> markers =
                                (Map<String, Object>) markerSetGetMarkersMethod.invoke(markerSet);
                        for (MarkerSpec spec : entry.getValue()) {
                            Object pos = vector3dCtor.newInstance(spec.x(), spec.y(), spec.z());
                            Object marker = poiMarkerCtor.newInstance(spec.label(), pos);
                            markers.put(spec.id(), marker);
                        }
                        sets.put(SET_KEY_PREFIX + mode, markerSet);
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            logger.warning("BlueMap layer refresh failed (" + e.getMessage() + ") - disabling layers.");
            ok = false; hardFailed = true;
        }
    }

    private boolean resolveShapes() {
        if (shapeResolved) {
            return shapeOk;
        }
        shapeResolved = true;
        try {
            // BlueMap 5.x keeps Shape in api.math; older lines used api.markers. Try both.
            Class<?> shapeClass;
            try { shapeClass = Class.forName("de.bluecolored.bluemap.api.math.Shape"); }
            catch (ClassNotFoundException e) { shapeClass = Class.forName("de.bluecolored.bluemap.api.markers.Shape"); }
            try {
                shapeCreateRect = shapeClass.getMethod("createRect", double.class, double.class, double.class, double.class);
            } catch (NoSuchMethodException ignored) {
                // Fall back to building the rect from four corner points.
                Class<?> vector2dClass = Class.forName("com.flowpowered.math.vector.Vector2d");
                vector2dCtor = vector2dClass.getConstructor(double.class, double.class);
                shapeCtor = shapeClass.getConstructor(vector2dClass.arrayType());
            }
            Class<?> shapeMarkerClass = Class.forName("de.bluecolored.bluemap.api.markers.ShapeMarker");
            try {
                shapeMarkerCtor = shapeMarkerClass.getConstructor(String.class, shapeClass, float.class);
                shapeMarkerNeedsY = true;
            } catch (NoSuchMethodException ignored) {
                shapeMarkerCtor = shapeMarkerClass.getConstructor(String.class, shapeClass);
                shapeMarkerNeedsY = false;
            }
            Class<?> colorClass = Class.forName("de.bluecolored.bluemap.api.math.Color");
            try { colorCtorRgbAlpha = colorClass.getConstructor(int.class, float.class); }
            catch (NoSuchMethodException ignored1) {
                try { colorCtorComponents = colorClass.getConstructor(int.class, int.class, int.class, float.class); }
                catch (NoSuchMethodException ignored2) { colorCtorInt = colorClass.getConstructor(int.class); }
            }
            try { shapeMarkerSetFill = shapeMarkerClass.getMethod("setFillColor", colorClass); }
            catch (NoSuchMethodException ignored) { shapeMarkerSetFill = null; }
            try { shapeMarkerSetLine = shapeMarkerClass.getMethod("setLineColor", colorClass); }
            catch (NoSuchMethodException ignored) { shapeMarkerSetLine = null; }
            shapeOk = true;
            logger.info("BlueMap shape support resolved - territory overlays live.");
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("BlueMap shape support unavailable (" + e.getMessage()
                    + ") - political layer falls back to labelled markers.");
            shapeOk = false;
            return false;
        }
    }

    private Object newColor(int rgb, double alpha) throws ReflectiveOperationException {
        if (colorCtorRgbAlpha != null) {
            return colorCtorRgbAlpha.newInstance(rgb & 0xFFFFFF, (float) alpha);
        }
        if (colorCtorComponents != null) {
            return colorCtorComponents.newInstance((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, (float) alpha);
        }
        int argb = ((int) (alpha * 255) << 24) | (rgb & 0xFFFFFF);
        return colorCtorInt.newInstance(argb);
    }

    private Object newRect(double x1, double z1, double x2, double z2) throws ReflectiveOperationException {
        if (shapeCreateRect != null) {
            return shapeCreateRect.invoke(null, x1, z1, x2, z2);
        }
        Object[] corners = new Object[]{
                vector2dCtor.newInstance(x1, z1), vector2dCtor.newInstance(x2, z1),
                vector2dCtor.newInstance(x2, z2), vector2dCtor.newInstance(x1, z2)};
        return shapeCtor.newInstance((Object) corners);
    }

    /**
     * Rebuild ONE territory layer (the political map) as filled shapes.
     * If the shape API is unavailable, the same data degrades to labelled
     * POI markers in the same set — the layer exists either way.
     * Main thread only.
     */
    @SuppressWarnings("unchecked")
    public synchronized void refreshShapes(String mode, List<ShapeSpec> shapes) {
        if (!resolve()) {
            return;
        }
        boolean shapesLive = resolveShapes();
        try {
            Collection<?> worlds = (Collection<?>) getWorldsMethod.invoke(blueMapApi);
            for (Object world : worlds) {
                Collection<?> maps = (Collection<?>) worldGetMapsMethod.invoke(world);
                for (Object map : maps) {
                    Map<String, Object> sets = (Map<String, Object>) mapGetMarkerSetsMethod.invoke(map);
                    Object markerSet = markerSetCtor.newInstance("Crown — " + mode);
                    applySetOptions(markerSet, mode);
                    Map<String, Object> markers =
                            (Map<String, Object>) markerSetGetMarkersMethod.invoke(markerSet);
                    for (ShapeSpec spec : shapes) {
                        Object marker;
                        if (shapesLive) {
                            Object shape = newRect(spec.x1(), spec.z1(), spec.x2(), spec.z2());
                            marker = shapeMarkerNeedsY
                                    ? shapeMarkerCtor.newInstance(spec.label(), shape, 70f)
                                    : shapeMarkerCtor.newInstance(spec.label(), shape);
                            if (shapeMarkerSetFill != null) {
                                shapeMarkerSetFill.invoke(marker, newColor(spec.rgb(), spec.fillAlpha()));
                            }
                            if (shapeMarkerSetLine != null) {
                                int line = spec.lineRgb() < 0 ? spec.rgb() : spec.lineRgb();
                                shapeMarkerSetLine.invoke(marker, newColor(line, Math.min(1.0, spec.fillAlpha() + 0.25)));
                            }
                        } else {
                            Object pos = vector3dCtor.newInstance(
                                    (spec.x1() + spec.x2()) / 2.0, 70.0, (spec.z1() + spec.z2()) / 2.0);
                            marker = poiMarkerCtor.newInstance(spec.label(), pos);
                        }
                        markers.put(spec.id(), marker);
                    }
                    sets.put(SET_KEY_PREFIX + mode, markerSet);
                }
            }
        } catch (ReflectiveOperationException e) {
            logger.warning("BlueMap territory refresh failed (" + e.getMessage() + ") - disabling layers.");
            ok = false; hardFailed = true;
        }
    }

    /**
     * Best-effort MarkerSet options, tolerated if the API lacks them:
     * every set toggleable in the web UI, and estimated layers ("Est. ...")
     * hidden by default since they are inference, not ground truth.
     */
    private void applySetOptions(Object markerSet, String mode) throws ReflectiveOperationException {
        try {
            Method setToggleable = markerSet.getClass().getMethod("setToggleable", boolean.class);
            setToggleable.invoke(markerSet, true);
        } catch (NoSuchMethodException ignored) {
            // Older/newer API without toggle support - labels still render.
        }
        if (mode.startsWith("Est.")) {
            try {
                Method setDefaultHidden = markerSet.getClass().getMethod("setDefaultHidden", boolean.class);
                setDefaultHidden.invoke(markerSet, true);
            } catch (NoSuchMethodException ignored) {
                // No default-hidden support - the layer just starts visible.
            }
        }
    }
}
