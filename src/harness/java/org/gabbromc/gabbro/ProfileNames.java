package org.gabbromc.gabbro;

import java.util.Set;
import java.util.regex.Pattern;

/** Workload directory names that cannot escape the profile root. */
final class ProfileNames {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{0,62}");
    private static final Set<String> RESERVED = Set.of(
            "status",
            "con",
            "prn",
            "aux",
            "nul",
            "com1",
            "com2",
            "com3",
            "com4",
            "com5",
            "com6",
            "com7",
            "com8",
            "com9",
            "lpt1",
            "lpt2",
            "lpt3",
            "lpt4",
            "lpt5",
            "lpt6",
            "lpt7",
            "lpt8",
            "lpt9");

    private ProfileNames() {
    }

    static boolean isSafe(String name) {
        return name != null && NAME.matcher(name).matches() && !RESERVED.contains(name);
    }
}
