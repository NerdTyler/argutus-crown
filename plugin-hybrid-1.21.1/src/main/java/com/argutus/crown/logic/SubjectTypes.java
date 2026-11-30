package com.argutus.crown.logic;

import java.util.List;

/**
 * §C1 trace: the lawful bond types of the §C1 subject system, in one home.
 * The lawful subject-bond types (1.2.4 pre-deploy parity fix PD-1).
 * The GUI type picker and tab completion have always offered exactly
 * these three; the text leg passed any token through to the manager,
 * which stored it verbatim — a bond of type BANANA was creatable by
 * text and by no other leg. The set now lives in one home: the GUI
 * picker, the completer and CrownManager.propose's validation all
 * read it from here.
 */
public final class SubjectTypes {
    private SubjectTypes() { }

    public static final List<String> ALL = List.of("VASSAL", "TRIBUTARY", "PUPPET");

    /** True when {@code type} names a lawful bond (case-insensitive). */
    public static boolean isValid(String type) {
        return type != null && ALL.contains(type.trim().toUpperCase());
    }
}
