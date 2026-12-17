package io.github.aimi.rag.workflow.core.flow;

import io.github.aimi.rag.workflow.core.exception.FlowValidationException;
import io.github.aimi.rag.workflow.core.flow.stage.BranchStage;
import io.github.aimi.rag.workflow.core.flow.stage.EndStage;
import io.github.aimi.rag.workflow.core.flow.stage.LoopStage;
import io.github.aimi.rag.workflow.core.flow.stage.OnStage;
import io.github.aimi.rag.workflow.core.flow.stage.ParallelStage;
import io.github.aimi.rag.workflow.core.flow.stage.StartStage;
import io.github.aimi.rag.workflow.core.flow.stage.StepStage;
import io.github.aimi.rag.workflow.core.model.FlowDecider;
import io.github.aimi.rag.workflow.core.step.EndStep;
import io.github.aimi.rag.workflow.core.step.ParallelEndStep;
import io.github.aimi.rag.workflow.core.step.ParallelStartStep;
import io.github.aimi.rag.workflow.core.step.StartStep;
import io.github.aimi.rag.workflow.core.step.Step;
import org.jgrapht.Graph;
import org.jgrapht.graph.DirectedPseudograph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;

/**
 * 流程构建基类：Stage 接口只是同一实例的静态视图，本类实现全部阶段，
 * 用「每帧一个 tails 集合 + 帧栈」表达主线与嵌套结构。
 *
 * @param <S> 具体 builder 的自身类型
 */
public abstract class AbstractFlowBuilder<S extends AbstractFlowBuilder<S>>
        implements StartStage<S>, StepStage<S>, BranchStage<S>,
                   OnStage<S>, LoopStage<S>, ParallelStage<S>, EndStage<S> {

    protected final Graph<FlowNode, FlowEdge> graph = new DirectedPseudograph<>(FlowEdge.class);
    protected FlowNode startNode;
    protected FlowNode endNode;

    private final Deque<Frame> frames = new ArrayDeque<>();
    private FlowNode lastNode;
    private int loopDeciderSeq = 0;
    private int parallelRegionSeq = 0;

    protected AbstractFlowBuilder() {
        frames.push(new RootFrame());
    }

    @SuppressWarnings("unchecked")
    protected S self() {
        return (S) this;
    }

    /**
     * 取最近一次通过 {@link #step(Step)} / {@link #decider(FlowDecider, String)} / {@link #to(Step)}
     * 加入的节点，供子类装配自定义结构（如工具循环回边）。
     */
    protected FlowNode lastNode() {
        return lastNode;
    }

    /**
     * 取当前分支帧的决策器节点（须处于 {@link #decider(FlowDecider, String)} 之后）。
     */
    protected FlowNode currentBranchDecider() {
        return requireBranchFrame().decider;
    }

    /**
     * 在两个已存在节点之间添加一条带状态的边，供子类装配自定义结构。
     */
    protected void link(FlowNode from, FlowNode to, FlowEdge edge) {
        connect(from, to, edge);
    }

    /**
     * 只把 {@code step} 注册为一个节点（不连接任何边、不影响帧的 tails），
     * 供子类用 {@link #link(FlowNode, FlowNode, FlowEdge)} 自行接线。
     */
    protected FlowNode addStepNode(Step<?, ?> step) {
        return addNode(new FlowNode(step));
    }

    @Override
    public S start() {
        if (startNode != null) {
            throw new FlowValidationException("Start node already added");
        }
        startNode = addNode(new FlowNode(StartStep.INSTANCE));
        frames.peek().tails.add(startNode);
        return self();
    }

    @Override
    public S step(Step<?, ?> step) {
        ensureStarted();
        FlowNode node = addNode(new FlowNode(step));
        linkIntoFrame(frames.peek(), node);
        lastNode = node;
        return self();
    }

    @Override
    public BranchStage<S> decider(FlowDecider decider, String name) {
        ensureStarted();
        FlowNode node = addNode(new FlowNode(decider, name));
        linkIntoFrame(frames.peek(), node);
        lastNode = node;
        frames.push(new BranchFrame(node));
        return self();
    }

    @Override
    public LoopStage<S> loop(FlowDecider decider) {
        return loop(decider, LoopConfig.defaultConfig());
    }

    @Override
    public LoopStage<S> loop(FlowDecider decider, LoopConfig config) {
        ensureStarted();
        LoopFrame loop = new LoopFrame(decider, config);
        loop.entryTails.addAll(effectiveTails(frames.peek()));
        frames.push(loop);
        return self();
    }

    @Override
    public ParallelStage<S> parallel() {
        return parallel(null, null);
    }

    @Override
    public ParallelStage<S> parallel(ExecutorService executor) {
        return parallel(executor, null);
    }

    @Override
    public ParallelStage<S> parallel(ExecutorService executor, ContextMerger merger) {
        ensureStarted();
        String regionId = "parallel-" + (parallelRegionSeq++);
        ParallelStartStep startStep = new ParallelStartStep(executor);
        startStep.setRegionId(regionId);
        FlowNode node = addNode(new FlowNode(startStep));
        linkIntoFrame(frames.peek(), node);
        frames.push(new ParallelFrame(node, merger, regionId));
        return self();
    }

    @Override
    public S onFailure(Step<?, ?> errorStep) {
        requireCurrentIsStep("onFailure()");
        FlowNode target = transitionNode(errorStep);
        connect(lastNode, target, new FlowEdge(FlowEdge.ERROR));
        return self();
    }

    @Override
    public S onFailureToEnd() {
        requireCurrentIsStep("onFailureToEnd()");
        FlowNode target = transitionNode(Flow.END_STEP);
        connect(lastNode, target, new FlowEdge(FlowEdge.ERROR));
        return self();
    }

    @Override
    public OnStage<S> on(String status) {
        BranchFrame frame = requireBranchFrame();
        frame.pendingStatus = status;
        return self();
    }

    @Override
    public BranchStage<S> to(Step<?, ?> step) {
        BranchFrame frame = requireBranchFrame();
        if (frame.pendingStatus == null) {
            throw new FlowValidationException("to() can only be called after on()");
        }
        if (!frame.tails.isEmpty()) {
            frame.closedTails.addAll(frame.tails);
        }
        FlowNode node = transitionNode(step);
        connect(frame.decider, node, new FlowEdge(frame.pendingStatus));
        frame.pendingStatus = null;
        frame.tails.clear();
        frame.tails.add(node);
        lastNode = node;
        return self();
    }

    @Override
    public S endBranch() {
        BranchFrame frame = requireBranchFrame();
        List<FlowNode> result = new ArrayList<>(frame.closedTails);
        result.addAll(frame.tails);
        frames.pop();
        frames.peek().tails.clear();
        frames.peek().tails.addAll(result);
        return self();
    }

    @Override
    public LoopStage<S> onFailureToLoopStart() {
        LoopFrame frame = requireLoopFrame();
        requireCurrentIsStep("onFailureToLoopStart()");
        frame.pendingContinues.add(new PendingLoopContinue(lastNode, null));
        return self();
    }

    @Override
    public LoopStage<S> onFailureToLoopStart(Step<?, ?> errorHandler) {
        LoopFrame frame = requireLoopFrame();
        requireCurrentIsStep("onFailureToLoopStart()");
        FlowNode handlerNode = addNode(new FlowNode(errorHandler));
        connect(lastNode, handlerNode, new FlowEdge(FlowEdge.ERROR));
        frame.pendingContinues.add(new PendingLoopContinue(lastNode, handlerNode));
        return self();
    }

    @Override
    public S endLoop() {
        LoopFrame frame = requireLoopFrame();
        if (frame.firstNode == null) {
            throw new FlowValidationException("Loop body must contain at least one step");
        }
        FlowNode deciderNode = addNode(new FlowNode(
                frame.decider, "loop-decider-" + (loopDeciderSeq++), frame.config));
        connectAll(frame.tails, deciderNode);
        connect(deciderNode, frame.firstNode, new FlowEdge(FlowEdge.LOOP));
        for (PendingLoopContinue pending : frame.pendingContinues) {
            if (pending.handler != null) {
                connect(pending.handler, deciderNode);
            } else {
                connect(pending.source, deciderNode, new FlowEdge(FlowEdge.ERROR));
            }
        }
        frames.pop();
        frames.peek().tails.clear();
        frames.peek().tails.add(deciderNode);
        return self();
    }

    @Override
    public ParallelStage<S> on() {
        ParallelFrame frame = requireParallelFrame();
        if (!frame.tails.isEmpty()) {
            frame.branchTails.addAll(frame.tails);
            frame.tails.clear();
        }
        return self();
    }

    @Override
    public S endParallel() {
        ParallelFrame frame = requireParallelFrame();
        if (!frame.tails.isEmpty()) {
            frame.branchTails.addAll(frame.tails);
            frame.tails.clear();
        }
        if (frame.branchTails.isEmpty()) {
            throw new FlowValidationException("Parallel region must contain at least one branch");
        }
        ParallelEndStep endStep = new ParallelEndStep(frame.merger);
        endStep.setRegionId(frame.regionId);
        FlowNode node = addNode(new FlowNode(endStep));
        for (FlowNode tail : frame.branchTails) {
            connect(tail, node);
        }
        frames.pop();
        frames.peek().tails.clear();
        frames.peek().tails.add(node);
        return self();
    }

    @Override
    public S end() {
        ensureStarted();
        FlowNode target = endNode();
        Frame frame = frames.peek();
        connectAll(frame.tails, target);
        frame.tails.clear();
        frame.tails.add(target);
        return self();
    }

    @Override
    public Flow build() {
        if (startNode == null) {
            throw new FlowValidationException("Flow must start with start()");
        }
        if (endNode == null) {
            throw new FlowValidationException("Flow is missing end(); call end() before build()");
        }
        if (frames.size() != 1) {
            throw new FlowValidationException("Flow has an unclosed structure");
        }
        Flow flow = new Flow(graph, startNode, endNode);
        new FlowValidator(graph, startNode, endNode).validate();
        return flow;
    }

    private void linkIntoFrame(Frame frame, FlowNode node) {
        connectAll(effectiveTails(frame), node);
        frame.tails.clear();
        frame.tails.add(node);
        if (frame instanceof LoopFrame && ((LoopFrame) frame).firstNode == null) {
            ((LoopFrame) frame).firstNode = node;
        }
    }

    private List<FlowNode> effectiveTails(Frame frame) {
        if (frame instanceof BranchFrame) {
            BranchFrame bf = (BranchFrame) frame;
            if (bf.tails.isEmpty()) {
                List<FlowNode> result = new ArrayList<>();
                result.add(bf.decider);
                return result;
            }
        } else if (frame instanceof LoopFrame) {
            LoopFrame lf = (LoopFrame) frame;
            if (lf.firstNode == null) {
                return lf.entryTails;
            }
        } else if (frame instanceof ParallelFrame) {
            ParallelFrame pf = (ParallelFrame) frame;
            if (pf.tails.isEmpty()) {
                List<FlowNode> result = new ArrayList<>();
                result.add(pf.startNode);
                return result;
            }
        }
        return frame.tails;
    }

    protected FlowNode endNode() {
        if (endNode == null) {
            endNode = addNode(new FlowNode(EndStep.INSTANCE));
        }
        return endNode;
    }

    private FlowNode transitionNode(Step<?, ?> step) {
        if (step == Flow.END_STEP) {
            return endNode();
        }
        if (step == Flow.START_STEP) {
            return startNode;
        }
        return addNode(new FlowNode(step));
    }

    private FlowNode addNode(FlowNode node) {
        graph.addVertex(node);
        return node;
    }

    private void connect(FlowNode from, FlowNode to) {
        if (from == to) {
            return;
        }
        graph.addEdge(from, to, new FlowEdge());
    }

    private void connect(FlowNode from, FlowNode to, FlowEdge edge) {
        if (from == to) {
            return;
        }
        graph.addEdge(from, to, edge);
    }

    private void connectAll(Collection<FlowNode> from, FlowNode to) {
        for (FlowNode node : from) {
            if (node == to) {
                continue;
            }
            graph.addEdge(node, to, new FlowEdge());
        }
    }

    private void ensureStarted() {
        if (startNode == null) {
            throw new FlowValidationException("Flow must start with start()");
        }
    }

    private void requireCurrentIsStep(String operation) {
        if (lastNode == null || !lastNode.isStep()) {
            throw new FlowValidationException(operation + " can only be called after a step");
        }
    }

    private BranchFrame requireBranchFrame() {
        Frame frame = frames.peek();
        if (!(frame instanceof BranchFrame)) {
            throw new FlowValidationException("not inside a branch");
        }
        return (BranchFrame) frame;
    }

    private LoopFrame requireLoopFrame() {
        Frame frame = frames.peek();
        if (!(frame instanceof LoopFrame)) {
            throw new FlowValidationException("not inside a loop");
        }
        return (LoopFrame) frame;
    }

    private ParallelFrame requireParallelFrame() {
        Frame frame = frames.peek();
        if (!(frame instanceof ParallelFrame)) {
            throw new FlowValidationException("not inside a parallel region");
        }
        return (ParallelFrame) frame;
    }

    private abstract static class Frame {
        final List<FlowNode> tails = new ArrayList<>();
    }

    private static final class RootFrame extends Frame {
    }

    private static final class BranchFrame extends Frame {
        final FlowNode decider;
        final List<FlowNode> closedTails = new ArrayList<>();
        String pendingStatus;

        BranchFrame(FlowNode decider) {
            this.decider = decider;
        }
    }

    private static final class LoopFrame extends Frame {
        final FlowDecider decider;
        final LoopConfig config;
        final List<FlowNode> entryTails = new ArrayList<>();
        final List<PendingLoopContinue> pendingContinues = new ArrayList<>();
        FlowNode firstNode;

        LoopFrame(FlowDecider decider, LoopConfig config) {
            this.decider = decider;
            this.config = config;
        }
    }

    private static final class ParallelFrame extends Frame {
        final FlowNode startNode;
        final ContextMerger merger;
        final String regionId;
        final List<FlowNode> branchTails = new ArrayList<>();

        ParallelFrame(FlowNode startNode, ContextMerger merger, String regionId) {
            this.startNode = startNode;
            this.merger = merger;
            this.regionId = regionId;
        }
    }

    private static final class PendingLoopContinue {
        final FlowNode source;
        final FlowNode handler;

        PendingLoopContinue(FlowNode source, FlowNode handler) {
            this.source = source;
            this.handler = handler;
        }
    }
}
