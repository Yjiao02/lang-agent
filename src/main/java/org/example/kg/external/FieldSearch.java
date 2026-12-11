package org.example.kg.external;

/**
 * Paged field search. Implemented by OpenAlex; kept as an interface so the
 * field builder can be tested without network access.
 */
public interface FieldSearch {

    FieldPage page(String topic, Integer yearFrom, String cursor, int perPage);
}
