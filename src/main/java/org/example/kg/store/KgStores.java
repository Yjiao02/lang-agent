package org.example.kg.store;

/**
 * Two graphs, one join key (paperId).
 *
 * <ul>
 *   <li>{@code biblio} — literature metadata: papers, authors, venues, citations.
 *       Rule-derived, cheap to rebuild, never touched by chemistry extraction.</li>
 *   <li>{@code chem} — chemistry content: experiments, molecules, reaction types,
 *       methods, concepts, contributions, evidence. LLM-derived, expensive.</li>
 * </ul>
 *
 * Keeping them physically separate means a failed chemistry extraction cannot
 * corrupt the bibliographic record, and each graph can be rebuilt on its own.
 */
public record KgStores(KgStore biblio, KgStore chem) {
}
