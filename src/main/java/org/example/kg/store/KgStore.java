package org.example.kg.store;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;

import java.util.List;
import java.util.Optional;

public interface KgStore {

    void upsert(KgBatch batch);

    Optional<KgNode> node(String id);

    List<KgNode> nodesByLabel(String label);

    List<KgEdge> edges();

    List<KgEdge> edgesFrom(String nodeId);

    List<KgEdge> edgesTo(String nodeId);

    String snapshotHash();
}
