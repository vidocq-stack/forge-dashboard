package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.ForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeNotFoundException;
import io.vidocq.tools.dashboard.forge.ForgeUnavailableException;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Vidocq version a commit of the monorepo holds: the literal {@code <version>} the root {@code pom.xml} gives its
 * project. A commit never changes, so what is read is kept for good, a missing or non-literal version too; a commit whose
 * pom could not be fetched (the forge failed) is left out and tried again at the next pass. Used by the loop's own thread only.
 */
final class VidocqVersions {

    private static final System.Logger LOG = System.getLogger(VidocqVersions.class.getName());
    private static final Pattern COMMENTS = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern PARENT = Pattern.compile("(?s)<parent>.*?</parent>");
    private static final Pattern VERSION = Pattern.compile("<version>\\s*([^<\\s]+)\\s*</version>");

    private final ForgeApi forge;
    /** The version of a commit, empty when its pom has none. */
    private final Map<String, Optional<String>> known = new HashMap<>();

    VidocqVersions(ForgeApi forge) {
        this.forge = forge;
    }

    /** The version of each commit whose pom is readable, by the commit as given. */
    Map<String, String> of(String owner, String repo, Collection<String> commits) {
        Map<String, String> found = new HashMap<>();
        for (String commit : commits) {
            if (commit == null || commit.isBlank()) {
                continue;
            }
            Optional<String> version = known.get(commit);
            if (version == null) {
                version = read(owner, repo, commit);
            }
            version.ifPresent(v -> found.put(commit, v));
        }
        return found;
    }

    /** What the pom says, remembered; when the forge failed nothing is remembered, so that the next pass tries again. */
    private Optional<String> read(String owner, String repo, String commit) {
        Optional<String> version;
        try {
            version = forge.readFile(owner, repo, commit, "pom.xml").flatMap(VidocqVersions::parse);
        } catch (ForgeNotFoundException none) {
            version = Optional.empty();
        } catch (ForgeUnavailableException down) {
            LOG.log(System.Logger.Level.WARNING, "Version of " + commit + " not read: " + down.getMessage());
            return Optional.empty();
        }
        known.put(commit, version);
        return version;
    }

    /** The project's own version: the first one once comments and the parent are out; not a property. */
    static Optional<String> parse(String pom) {
        if (pom == null) {
            return Optional.empty();
        }
        String text = PARENT.matcher(COMMENTS.matcher(pom).replaceAll("")).replaceFirst("");
        Matcher version = VERSION.matcher(text);
        if (!version.find() || version.group(1).contains("${")) {
            return Optional.empty();
        }
        return Optional.of(version.group(1));
    }
}
