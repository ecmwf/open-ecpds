// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import java.util.List;
import java.util.Set;

/** Native client-side listing filters; duplicate identity excludes location and timestamp. */
public enum ListMode {
    FULL, DEDUPLICATE, ONLY_DUPLICATES;

    boolean include(Field field, Set<List<String>> seen) {
        if (this == FULL)
            return true;
        // KeyStore fingerprints are ordered colon-joined values, separately at each schema level.
        List<String> identity = field.parts().stream().map(part -> String.join(":", part.values().values())).toList();
        boolean first = seen.add(identity);
        return this == DEDUPLICATE ? first : !first;
    }
}
