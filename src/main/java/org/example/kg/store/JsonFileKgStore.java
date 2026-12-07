package org.example.kg.store;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.config.KgProperties;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Default backend: a JSON snapshot with atomic replace. All queries are
 * answered from memory; the file is only a durability boundary. Swap for
 * Neo4jKgStore when Docker is available.
 */
@Component
public class JsonFileKgStore implements KgStore {

    private final Path file;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, KgNode> nodes = new LinkedHashMap<>();
    private final Map<String, KgEdge> edges = new LinkedHashMap<>();

    @Autowired
    public JsonFileKgStore(KgProperties props) {
        this(Path.of(props.storePath()));
    }

    public JsonFileKgStore(Path file) {
        this.file = file;
        load();
    }

    @Override
    public synchronized void upsert(KgBatch batch) {
        for (KgNode node : batch.nodes()) {
            nodes.merge(node.id(), node, JsonFileKgStore::mergeNode);
        }
        for (KgEdge edge : batch.edges()) {
            edges.put(edgeId(edge), edge);
        }
        persist();
    }

    @Override
    public Optional<KgNode> node(String id) {
        return Optional.ofNullable(nodes.get(id));
    }

    @Override
    public List<KgNode> nodesByLabel(String label) {
        return nodes.values().stream().filter(n -> n.label().equals(label)).toList();
    }

    @Override
    public List<KgEdge> edges() {
        return List.copyOf(edges.values());
    }

    @Override
    public List<KgEdge> edgesFrom(String nodeId) {
        return edges.values().stream().filter(e -> e.fromId().equals(nodeId)).toList();
    }

    @Override
    public List<KgEdge> edgesTo(String nodeId) {
        return edges.values().stream().filter(e -> e.toId().equals(nodeId)).toList();
    }

    @Override
    public String snapshotHash() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            nodes.keySet().stream().sorted()
                    .forEach(id -> digest.update((id + "\n").getBytes(StandardCharsets.UTF_8)));
            edges.keySet().stream().sorted()
                    .forEach(id -> digest.update((id + "\n").getBytes(StandardCharsets.UTF_8)));
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("cannot hash snapshot", e);
        }
    }

    private static KgNode mergeNode(KgNode oldNode, KgNode newNode) {
        Map<String, Object> props = new LinkedHashMap<>(oldNode.props());
        props.putAll(newNode.props());
        return new KgNode(newNode.id(), newNode.label(), newNode.key(), props);
    }

    private static String edgeId(KgEdge edge) {
        return edge.fromId() + "->" + edge.type() + "->" + edge.toId();
    }

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            Map<String, Object> snapshot = mapper.readValue(file.toFile(),
                    new TypeReference<Map<String, Object>>() {
                    });
            List<KgNode> loadedNodes = mapper.convertValue(snapshot.getOrDefault("nodes", List.of()),
                    new TypeReference<List<KgNode>>() {
                    });
            List<KgEdge> loadedEdges = mapper.convertValue(snapshot.getOrDefault("edges", List.of()),
                    new TypeReference<List<KgEdge>>() {
                    });
            loadedNodes.forEach(n -> nodes.put(n.id(), n));
            loadedEdges.forEach(e -> edges.put(edgeId(e), e));
        } catch (IOException e) {
            throw new IllegalStateException("failed to load " + file, e);
        }
    }

    private void persist() {
        try {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            List<KgNode> sortedNodes = new ArrayList<>(nodes.values());
            sortedNodes.sort(Comparator.comparing(KgNode::id));
            List<KgEdge> sortedEdges = new ArrayList<>(edges.values());
            sortedEdges.sort(Comparator.comparing(JsonFileKgStore::edgeId));
            snapshot.put("nodes", sortedNodes);
            snapshot.put("edges", sortedEdges);

            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), snapshot);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("failed to persist " + file, e);
        }
    }
}
