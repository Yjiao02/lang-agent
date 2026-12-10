package org.example.kg.external;

import java.util.List;

/**
 * External literature search. Kept as an interface so the solve workflow can
 * be tested without network access.
 */
public interface LiteratureSearch {

    List<OpenAlexWork> search(String query, int limit);
}
