package org.example.kg.model;

import java.util.List;

public record KgBatch(List<KgNode> nodes, List<KgEdge> edges) {
}
