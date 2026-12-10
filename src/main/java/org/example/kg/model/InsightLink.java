package org.example.kg.model;

public record InsightLink(String fromKind, String fromName, String relation,
                          String toKind, String toName) {
}
