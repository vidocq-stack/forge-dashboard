package io.vidocq.tools.dashboard.security;

import java.util.Arrays;
import java.util.Optional;

/**
 * The rows of the security tab, from the {@code group} of each components.json entry, in their order on screen.
 * {@code build} (vidocq-parent) and the incubator have none.
 */
public enum Profile {
    CORE("jakartaee-core"), WEB("jakartaee-webprofile"), MICRO("microprofile"), TRANSPORT("transport"),
    RUNTIME("runtime");

    private final String group;

    Profile(String group) {
        this.group = group;
    }

    public String group() {
        return group;
    }

    public static Optional<Profile> ofGroup(String group) {
        return Arrays.stream(values()).filter(p -> p.group.equals(group)).findFirst();
    }
}
