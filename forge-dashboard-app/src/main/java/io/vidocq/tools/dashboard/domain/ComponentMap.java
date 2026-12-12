package io.vidocq.tools.dashboard.domain;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The {@code components.json} of a monorepo: the tag of each component, its folder, its group and its maturity level,
 * in the file's order. A file belongs to the component whose folder holds it, the longest folder when they are nested.
 */
public record ComponentMap(List<Component> components) {

    /** A repository without {@code components.json}, or with one that cannot be read. */
    public static final ComponentMap EMPTY = new ComponentMap(List.of());

    private static final Jsonb JSONB = JsonbBuilder.create();

    /**
     * A component: its PR title tag (« VAUBAN »), its folder without a trailing « / », its group (« jakartaee-core »)
     * and its maturity level (« stable », « preview », « incubator »); {@code null} when the entry has none.
     */
    public record Component(String tag, String path, String group, String level) {
    }

    /** The raw file; its description is not read. */
    public record RawMap(List<Component> components) {
    }

    public ComponentMap {
        components = List.copyOf(components);
    }

    /** The map of a {@code components.json}; {@link #EMPTY} when it cannot be read. */
    public static ComponentMap parse(String json) {
        try {
            RawMap raw = JSONB.fromJson(json, RawMap.class);
            if (raw == null || raw.components() == null) {
                return EMPTY;
            }
            return new ComponentMap(raw.components().stream()
                    .filter(c -> c != null && c.tag() != null && !c.tag().isBlank()
                            && c.path() != null && !c.path().isBlank())
                    .map(c -> new Component(c.tag(), strip(c.path()), c.group(), c.level()))
                    .toList());
        } catch (RuntimeException unreadable) {
            return EMPTY;
        }
    }

    public boolean isEmpty() {
        return components.isEmpty();
    }

    /** The tags of the components that {@code files} touch, each once, in the order of the map. */
    public List<String> tagsOf(Collection<String> files) {
        Set<Integer> touched = new TreeSet<>();
        for (String file : files) {
            int best = -1;
            for (int i = 0; i < components.size(); i++) {
                String path = components.get(i).path();
                if (holds(path, file) && (best < 0 || path.length() > components.get(best).path().length())) {
                    best = i;
                }
            }
            if (best >= 0) {
                touched.add(best);
            }
        }
        return touched.stream().map(i -> components.get(i).tag()).toList();
    }

    /** Whether {@code folder} holds {@code file}: the same path, or one under it (a folder ends at a « / »). */
    public static boolean holds(String folder, String file) {
        return Objects.equals(folder, file) || file != null && file.startsWith(folder + "/");
    }

    private static String strip(String path) {
        String p = path.strip();
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
