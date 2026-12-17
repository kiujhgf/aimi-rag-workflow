package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.exception.FlowValidationException;
import io.github.aimi.rag.workflow.core.step.ParallelEndStep;
import io.github.aimi.rag.workflow.core.step.ParallelStartStep;
import org.jgrapht.Graph;
import org.jgrapht.alg.cycle.CycleDetector;
import org.jgrapht.graph.DirectedPseudograph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Validates flow graph structure: orphan nodes, condition conflicts,
 * parallel region pairing, and illegal cycles.
 */
public class FlowValidator {

    private final Graph<FlowNode, FlowEdge> graph;
    private final FlowNode startNode;
    private final FlowNode endNode;

    public FlowValidator(Graph<FlowNode, FlowEdge> graph, FlowNode startNode, FlowNode endNode) {
        this.graph = graph;
        this.startNode = startNode;
        this.endNode = endNode;
    }

    public void validate() {
        validateEndReachable();
        validateNoOrphanNodes();
        validateConditionConflicts();
        validateParallelRegions();
        validateNoIllegalCycles();
    }

    private void validateNoOrphanNodes() {
        if (startNode == null) {
            throw new FlowValidationException("Start node is missing");
        }

        Set<FlowNode> reachable = new HashSet<>();
        Queue<FlowNode> queue = new LinkedList<>();
        queue.add(startNode);
        reachable.add(startNode);

        while (!queue.isEmpty()) {
            FlowNode current = queue.poll();
            for (FlowEdge edge : graph.outgoingEdgesOf(current)) {
                FlowNode target = graph.getEdgeTarget(edge);
                if (!reachable.contains(target)) {
                    reachable.add(target);
                    queue.add(target);
                }
            }
        }

        List<String> orphans = new ArrayList<>();
        for (FlowNode node : graph.vertexSet()) {
            if (!reachable.contains(node)) {
                orphans.add(node.getName());
            }
        }

        if (!orphans.isEmpty()) {
            throw new FlowValidationException("Orphan nodes not reachable from START: " + orphans);
        }
    }

    private void validateEndReachable() {
        if (endNode == null) {
            throw new FlowValidationException("End node is missing");
        }
        if (startNode == null) {
            throw new FlowValidationException("Start node is missing");
        }

        Set<FlowNode> visited = new HashSet<>();
        Queue<FlowNode> queue = new LinkedList<>();
        queue.add(startNode);
        visited.add(startNode);

        boolean endFound = false;
        while (!queue.isEmpty()) {
            FlowNode current = queue.poll();
            if (current.equals(endNode)) {
                endFound = true;
                break;
            }
            for (FlowEdge edge : graph.outgoingEdgesOf(current)) {
                FlowNode target = graph.getEdgeTarget(edge);
                if (!visited.contains(target)) {
                    visited.add(target);
                    queue.add(target);
                }
            }
        }

        if (!endFound) {
            throw new FlowValidationException("END node is not reachable from START");
        }
    }

    private void validateConditionConflicts() {
        for (FlowNode node : graph.vertexSet()) {
            if (!node.isDecider()) {
                continue;
            }

            Map<String, Integer> statusCount = new HashMap<>();
            for (FlowEdge edge : graph.outgoingEdgesOf(node)) {
                String status = edge.getStatus();
                if (status == null) {
                    status = FlowEdge.WILDCARD;
                }
                statusCount.merge(status, 1, Integer::sum);
            }

            List<String> conflicts = new ArrayList<>();
            for (Map.Entry<String, Integer> entry : statusCount.entrySet()) {
                if (entry.getValue() > 1) {
                    conflicts.add("'" + entry.getKey() + "' x" + entry.getValue());
                }
            }

            if (!conflicts.isEmpty()) {
                throw new FlowValidationException(
                        "Decider '" + node.getName() + "' has duplicate conditions: " + conflicts);
            }
        }
    }

    private void validateParallelRegions() {
        Map<String, FlowNode> endByRegionId = new HashMap<>();
        for (FlowNode node : graph.vertexSet()) {
            if (isParallelEnd(node)) {
                ParallelEndStep end = (ParallelEndStep) node.getStep();
                endByRegionId.put(end.getRegionId(), node);
            }
        }

        for (FlowNode node : graph.vertexSet()) {
            if (!isParallelStart(node)) {
                continue;
            }
            ParallelStartStep start = (ParallelStartStep) node.getStep();
            FlowNode end = endByRegionId.get(start.getRegionId());
            if (end == null) {
                throw new FlowValidationException(
                        "Parallel region '" + start.getRegionId() + "' has no matching PARALLEL_END");
            }

            int branches = 0;
            for (FlowEdge edge : graph.outgoingEdgesOf(node)) {
                if (!graph.getEdgeTarget(edge).equals(end)) {
                    branches++;
                }
            }
            if (branches == 0) {
                throw new FlowValidationException(
                        "Parallel region '" + start.getRegionId() + "' has no branches");
            }
        }
    }

    private void validateNoIllegalCycles() {
        Graph<FlowNode, FlowEdge> nonLoopGraph = new DirectedPseudograph<>(FlowEdge.class);
        for (FlowNode node : graph.vertexSet()) {
            nonLoopGraph.addVertex(node);
        }
        for (FlowEdge edge : graph.edgeSet()) {
            if (FlowEdge.LOOP.equals(edge.getStatus())) {
                continue;
            }
            nonLoopGraph.addEdge(graph.getEdgeSource(edge), graph.getEdgeTarget(edge), edge);
        }

        CycleDetector<FlowNode, FlowEdge> detector = new CycleDetector<>(nonLoopGraph);
        Set<FlowNode> cycleNodes = detector.findCycles();

        if (!cycleNodes.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (FlowNode node : cycleNodes) {
                names.add(node.getName());
            }
            throw new FlowValidationException(
                    "Illegal cycle detected (not created by loop()/endLoop()): " + names);
        }
    }

    private boolean isParallelStart(FlowNode node) {
        return node.isStep() && node.getStep() instanceof ParallelStartStep;
    }

    private boolean isParallelEnd(FlowNode node) {
        return node.isStep() && node.getStep() instanceof ParallelEndStep;
    }
}
