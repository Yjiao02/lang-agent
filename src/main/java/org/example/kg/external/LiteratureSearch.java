package org.example.kg.external;

import java.util.List;

/**
 * External literature search. Kept as an interface so the solve workflow can
 * be tested without network access.
 */
public interface LiteratureSearch {

    List<LiteratureWork> search(String query, int limit);

    /** Lower runs first; OpenAlex (abstracts) should win de-duplication. */
    default int order() {
        return 10;
    }
}
