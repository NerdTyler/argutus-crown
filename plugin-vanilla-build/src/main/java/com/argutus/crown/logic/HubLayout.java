package com.argutus.crown.logic;

/**
 * §C12.11 trace: a Surfaces (interface law) primitive — panel geometry both legs share (§C12.11).
 * CrownHub panel geometry as pure constants (1.2.6 GUI-flow fix,
 * audit L1). The Back arrow lives at {@code size - 5} on every panel;
 * in 1.2.5 the Discovery detail panel placed its buyclaim purchase on
 * exactly that slot of its 27-slot inventory, overwriting Back for
 * the panel's only audience (the charter holder). The layout now
 * lives here so the collision is pinned by HubLayoutTest instead of
 * by a holder's misclick.
 */
public final class HubLayout {

    private HubLayout() {}

    /** The Back arrow's slot on a panel of {@code size} slots: five from the end, always. */
    public static int backSlot(int size) { return size - 5; }

    /** Discovery detail (27 slots): release first refusal. */
    public static final int DISCOVERY_RELEASE_SLOT = 20;

    /** Discovery detail (27 slots): buyclaim — clear of the Back slot (22) since 1.2.6. */
    public static final int DISCOVERY_BUYCLAIM_SLOT = 21;

    /** Confirm screen (27 slots): the CONFIRM button. */
    public static final int CONFIRM_YES_SLOT = 11;

    /** Confirm screen (27 slots): the Cancel button. */
    public static final int CONFIRM_NO_SLOT = 15;
}
