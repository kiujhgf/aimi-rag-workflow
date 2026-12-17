package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.exception.FlowException;
import io.github.aimi.rag.workflow.core.exception.StepExecuteException;
import io.github.aimi.rag.workflow.core.model.FlowContext;
import io.github.aimi.rag.workflow.core.model.FlowContextKeys;
import io.github.aimi.rag.workflow.core.model.StepErrorInfo;
import io.github.aimi.rag.workflow.core.model.StepStatus;
import io.github.aimi.rag.workflow.core.step.EndStep;
import io.github.aimi.rag.workflow.core.step.ParallelEndStep;
import io.github.aimi.rag.workflow.core.step.ParallelStartStep;
import io.github.aimi.rag.workflow.core.step.StartStep;
import io.github.aimi.rag.workflow.core.step.Step;
import org.jgrapht.Graph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

public class Flow {

    public static final Step<?, ?> START_STEP = StartStep.INSTANCE;
    public static final Step<?, ?> END_STEP = EndStep.INSTANCE;

    private static final int DEFAULT_LOOP_MAX_ITERATIONS = 20;

    private final Graph<FlowNode, FlowEdge> graph;
    private final FlowNode startNode;
    private final FlowNode endNode;
    private final List<FlowExecutionListener> listeners = new ArrayList<>();

    /** 循环回边目标（body 首节点）→ 循环 decider 列表，用于每次进入循环时重置计数。 */
    private final Map<FlowNode, List<FlowNode>> loopDecidersByEntry = new HashMap<>();
    /** regionId → 并发区域结束节点，用于嵌套时精确配对。 */
    private final Map<String, FlowNode> parallelEndByRegionId = new HashMap<>();

    public Flow(Graph<FlowNode, FlowEdge> graph, FlowNode startNode, FlowNode endNode) {
        this.graph = graph;
        this.startNode = startNode;
        this.endNode = endNode;
        indexGraph();
    }

    private void indexGraph() {
        for (FlowEdge edge : graph.edgeSet()) {
            if (FlowEdge.LOOP.equals(edge.getStatus())) {
                FlowNode decider = graph.getEdgeSource(edge);
                FlowNode entry = graph.getEdgeTarget(edge);
                loopDecidersByEntry.computeIfAbsent(entry, k -> new ArrayList<>()).add(decider);
            }
        }
        for (FlowNode node : graph.vertexSet()) {
            if (node.isStep() && node.getStep() instanceof ParallelEndStep) {
                ParallelEndStep end = (ParallelEndStep) node.getStep();
                parallelEndByRegionId.put(end.getRegionId(), node);
            }
        }
    }

    FlowNode getStartNode() {
        return startNode;
    }

    FlowNode getEndNode() {
        return endNode;
    }

    Graph<FlowNode, FlowEdge> getGraph() {
        return graph;
    }

    public void addListener(FlowExecutionListener listener) {
        listeners.add(listener);
    }

    public List<FlowExecutionListener> getListeners() {
        return listeners;
    }

    public FlowContext execute(FlowContext context) {
        if (context == null) {
            context = FlowContext.create();
        }
        context.setIfAbsent(FlowContextKeys.EXECUTION_ID, UUID.randomUUID().toString());

        notifyFlowStart(context);

        try {
            Map<String, Integer> loopCounters = new ConcurrentHashMap<>();
            FlowNode current = startNode;

            while (current != null) {
                if (current.equals(endNode)) {
                    break;
                }

                String stepName = current.getName();
                notifyStepStart(stepName, context);

                try {
                    if (isParallelStart(current)) {
                        current = executeParallel(current, context, loopCounters);
                        continue;
                    }

                    StepStatus status;
                    String deciderResult = null;

                    if (current.isDecider()) {
                        deciderResult = current.decide(context);
                        status = StepStatus.FINISHED;
                    } else {
                        status = current.execute(context);
                    }

                    notifyStepSuccess(stepName, status, context);

                    if (status == StepStatus.FAILED) {
                        FlowException ex = new FlowException("Flow failed at step: " + stepName);
                        notifyStepFailure(stepName, ex, context);
                        FlowNode errorNode = findErrorNode(current);
                        if (errorNode != null) {
                            context.set(StepErrorInfo.CONTEXT_KEY, new StepErrorInfo(stepName, ex));
                            current = errorNode;
                            continue;
                        }
                        throw ex;
                    }

                    if (status == StepStatus.END) {
                        current = endNode;
                        continue;
                    }

                    FlowNode next = findNextNode(current, deciderResult);
                    advanceLoopCounter(current, next, loopCounters);
                    current = next;

                } catch (StepExecuteException e) {
                    FlowNode errorNode = findErrorNode(current);
                    notifyStepFailure(stepName, e, context);
                    if (errorNode != null) {
                        context.set(StepErrorInfo.CONTEXT_KEY, new StepErrorInfo(stepName, e));
                        current = errorNode;
                        continue;
                    }
                    throw new FlowException("Flow failed at step: " + stepName, e);
                } catch (FlowException e) {
                    notifyStepFailure(stepName, e, context);
                    throw e;
                } catch (Exception e) {
                    FlowException flowEx = new FlowException("Unexpected error at step: " + stepName, e);
                    notifyStepFailure(stepName, flowEx, context);
                    throw flowEx;
                }
            }

            notifyFlowComplete(context);
            return context;

        } catch (FlowException e) {
            notifyFlowFailure(e, context);
            throw e;
        }
    }

    private boolean isParallelStart(FlowNode node) {
        return node.isStep() && node.getStep() instanceof ParallelStartStep;
    }

    private boolean isParallelEnd(FlowNode node) {
        return node.isStep() && node.getStep() instanceof ParallelEndStep;
    }

    private boolean isLoopBack(FlowNode from, FlowNode to) {
        Set<FlowEdge> edges = graph.getAllEdges(from, to);
        for (FlowEdge edge : edges) {
            if (FlowEdge.LOOP.equals(edge.getStatus())) {
                return true;
            }
        }
        return false;
    }

    private void advanceLoopCounter(FlowNode current, FlowNode next, Map<String, Integer> loopCounters) {
        if (next == null) {
            return;
        }
        if (isLoopBack(current, next)) {
            int maxIterations = current.getLoopConfig() != null
                    ? current.getLoopConfig().getMaxIterations()
                    : DEFAULT_LOOP_MAX_ITERATIONS;
            Integer count = loopCounters.merge(current.getName(), 1, Integer::sum);
            if (count > maxIterations) {
                throw new FlowException(
                        "Loop exceeded max iterations (" + maxIterations + ") at: " + current.getName());
            }
            // 其它共享该入口的循环被重新进入，重置其计数
            resetSiblingLoops(next, current, loopCounters);
        } else {
            resetSiblingLoops(next, null, loopCounters);
        }
    }

    private void resetSiblingLoops(FlowNode entry, FlowNode exclude, Map<String, Integer> loopCounters) {
        List<FlowNode> deciders = loopDecidersByEntry.get(entry);
        if (deciders == null) {
            return;
        }
        for (FlowNode decider : deciders) {
            if (!decider.equals(exclude)) {
                loopCounters.remove(decider.getName());
            }
        }
    }

    private FlowNode findNextNode(FlowNode current, String deciderResult) {
        Set<FlowEdge> outgoingEdges = graph.outgoingEdgesOf(current);

        if (outgoingEdges.isEmpty()) {
            return null;
        }

        if (deciderResult != null) {
            for (FlowEdge edge : outgoingEdges) {
                if (deciderResult.equals(edge.getStatus())) {
                    return graph.getEdgeTarget(edge);
                }
            }
        }

        for (FlowEdge edge : outgoingEdges) {
            if (edge.isWildcard()) {
                return graph.getEdgeTarget(edge);
            }
        }

        // 步骤节点可能只通过 LOOP 回边返回决策器（如工具节点回到工具路由决策器），
        // 此时没有任何 wildcard 出边，需沿 LOOP 回边继续。
        for (FlowEdge edge : outgoingEdges) {
            if (FlowEdge.LOOP.equals(edge.getStatus())) {
                return graph.getEdgeTarget(edge);
            }
        }

        return null;
    }

    private FlowNode findErrorNode(FlowNode node) {
        for (FlowEdge edge : graph.outgoingEdgesOf(node)) {
            if (edge.isError()) {
                return graph.getEdgeTarget(edge);
            }
        }
        return null;
    }

    private FlowNode executeParallel(FlowNode parallelStartNode, FlowContext mainContext,
                                     Map<String, Integer> loopCounters) {
        ParallelStartStep parallelStartStep = (ParallelStartStep) parallelStartNode.getStep();

        parallelStartNode.execute(mainContext);

        ExecutorService executor = parallelStartStep.getExecutorService();
        if (executor == null) {
            throw new FlowException("Parallel executor is not available");
        }

        try {
            Set<FlowEdge> outgoingEdges = graph.outgoingEdgesOf(parallelStartNode);
            List<FlowNode> branchStarts = new ArrayList<>();
            for (FlowEdge edge : outgoingEdges) {
                branchStarts.add(graph.getEdgeTarget(edge));
            }

            FlowNode parallelEndNode = parallelEndByRegionId.get(parallelStartStep.getRegionId());
            if (parallelEndNode == null) {
                throw new FlowException(
                        "Parallel end node not found for region " + parallelStartStep.getRegionId());
            }

            List<CompletableFuture<FlowContext>> futures = new ArrayList<>();
            for (FlowNode branchStart : branchStarts) {
                futures.add(CompletableFuture.supplyAsync(() -> {
                    FlowContext subContext = FlowContext.create();
                    executeBranch(branchStart, subContext, loopCounters);
                    return subContext;
                }, executor));
            }

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

            ParallelEndStep parallelEndStep = (ParallelEndStep) parallelEndNode.getStep();
            parallelEndStep.clearSubContexts();
            for (CompletableFuture<FlowContext> future : futures) {
                parallelEndStep.addSubContext(future.join());
            }

            parallelEndNode.execute(mainContext);

            return findNextNode(parallelEndNode, null);
        } finally {
            parallelStartStep.shutdownExecutor();
        }
    }

    private void executeBranch(FlowNode startNode, FlowContext context, Map<String, Integer> loopCounters) {
        FlowNode current = startNode;

        while (current != null) {
            if (isParallelEnd(current)) {
                break;
            }

            if (isParallelStart(current)) {
                current = executeParallel(current, context, loopCounters);
                continue;
            }

            if (current.isDecider()) {
                String result = current.decide(context);
                FlowNode next = findNextNode(current, result);
                advanceLoopCounter(current, next, loopCounters);
                current = next;
                continue;
            }

            StepStatus status;
            try {
                status = current.execute(context);
            } catch (StepExecuteException e) {
                FlowNode errorNode = findErrorNode(current);
                if (errorNode == null) {
                    throw e;
                }
                context.set(StepErrorInfo.CONTEXT_KEY, new StepErrorInfo(current.getName(), e));
                current = errorNode;
                continue;
            }
            if (status == StepStatus.FAILED) {
                FlowNode errorNode = findErrorNode(current);
                if (errorNode == null) {
                    throw new FlowException("Branch failed at step: " + current.getName());
                }
                context.set(StepErrorInfo.CONTEXT_KEY, new StepErrorInfo(current.getName(),
                        new FlowException("Step '" + current.getName() + "' returned FAILED status")));
                current = errorNode;
                continue;
            }
            if (status == StepStatus.END) {
                break;
            }
            FlowNode next = findNextNode(current, null);
            advanceLoopCounter(current, next, loopCounters);
            current = next;
        }
    }

    private void notifyFlowStart(FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onFlowStart(context);
        }
    }

    private void notifyStepStart(String stepName, FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onStepStart(stepName, context);
        }
    }

    private void notifyStepSuccess(String stepName, StepStatus status, FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onStepSuccess(stepName, status, context);
        }
    }

    private void notifyStepFailure(String stepName, Throwable error, FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onStepFailure(stepName, error, context);
        }
    }

    private void notifyFlowComplete(FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onFlowComplete(context);
        }
    }

    private void notifyFlowFailure(Throwable error, FlowContext context) {
        for (FlowExecutionListener listener : listeners) {
            listener.onFlowFailure(error, context);
        }
    }
}
