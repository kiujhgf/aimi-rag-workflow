## ADDED Requirements

### Requirement: Stage interfaces narrow the legal actions inside sub-structures

The DSL SHALL expose operations through stage interfaces (`StartStage`, `StepStage`, `BranchStage`,
`OnStage`, `LoopStage`, `ParallelStage`, `EndStage`) whose return types narrow what can be called next,
so that inside a branch/loop/parallel region the terminal operations are unavailable.

#### Scenario: No end inside a branch

- **WHEN** the flow is inside `BranchStage` (after `decider`)
- **THEN** only `on(status)`, `step(...)`, `onFailure(...)`, `onFailureToEnd()` and `endBranch()` are available
- **AND** `end()` or `build()` there does not compile

#### Scenario: on requires a target

- **WHEN** `on(status)` is called on `BranchStage`
- **THEN** it returns `OnStage`, whose only operation is `to(Step)`

#### Scenario: loop and parallel are scoped

- **WHEN** the flow is inside `LoopStage` / `ParallelStage`
- **THEN** only their own operations (including `onFailure*`) plus the exit method (`endLoop` / `endParallel`) are available

### Requirement: A single builder implements all stages via CRTP

One implementation class SHALL implement every stage interface (`AbstractFlowBuilder<S extends AbstractFlowBuilder<S>>`),
and stage methods SHALL return `self()` so a stage transition only narrows the static view, never creates a new instance.

#### Scenario: Same instance across stages

- **WHEN** `decider(decider, name)` returns a `BranchStage`
- **THEN** it is the same object created by `create()`
- **AND** `endBranch()` returns that same object to the parent stage

#### Scenario: Subclass reuses all stages

- **WHEN** `RetryFlowBuilder extends AbstractFlowBuilder<RetryFlowBuilder>` declares a new `RetryStage`
- **THEN** it inherits every stage implementation without overriding them
- **AND** existing stage interfaces are untouched

### Requirement: Build state uses tail set and frame stack

The builder SHALL track unfinished graph tails as a list and nested structure frames as a stack,
instead of a single cursor plus boolean flags.

#### Scenario: Multiple tails converge implicitly

- **WHEN** several tails are pending (e.g. parallel branches)
- **THEN** appending the next node connects every pending tail to it, without an explicit merge call

#### Scenario: Nested frames

- **WHEN** a structure is entered while another frame is active
- **THEN** the inner frame is pushed and resolved independently, and closing it restores the outer tails

#### Scenario: No null-cursor multi-meaning

- **WHEN** the builder is between branches or just started
- **THEN** its state is expressed by the tail list and frame stack, not by a null cursor

### Requirement: Cursor rewind is not part of the DSL

The builder SHALL NOT expose any `from(...)` operation to move a cursor back to a previously added node.
Re-joining a path SHALL be expressed by leaving the branch region with `endBranch()` and letting the next
node connect every pending tail.

#### Scenario: Branch tails rejoin without rewind

- **WHEN** several branches were declared with `on(status).to(step)` and `endBranch()` is called
- **THEN** every branch tail stays pending in the tail list
- **AND** the next `step(...)` connects all of them, and `end()` connects all of them to END
- **AND** no step-to-node index is required

### Requirement: Structures nest to arbitrary depth

`loop`, `parallel` and `decider` regions SHALL be declarable inside each other to arbitrary depth.
Each nesting level SHALL keep its own tails and SHALL resolve to the enclosing level on close.

#### Scenario: Nested loop keeps an independent iteration budget

- **WHEN** a loop is declared inside another loop
- **THEN** the inner loop's iteration count restarts on every outer iteration
- **AND** the outer loop's count is unaffected by inner iterations
- **AND** both loops keep the `maxIterations` protection

#### Scenario: Loop inside a parallel branch

- **WHEN** a loop is declared inside a parallel branch
- **THEN** that branch executes the loop with its own iteration protection
- **AND** other branches are unaffected

#### Scenario: Parallel inside a parallel branch

- **WHEN** a parallel region is declared inside a parallel branch
- **THEN** each region pairs with its own `ParallelEnd`
- **AND** the inner region merges into the enclosing branch context before the outer merge

#### Scenario: Closing method must match the open structure

- **WHEN** `endLoop()`, `endParallel()` or `endBranch()` is called with a different structure on top of the frame stack
- **THEN** a `FlowValidationException` is thrown

#### Scenario: Unclosed structure

- **WHEN** `build()` is called while a loop / parallel / branch region is still open
- **THEN** a `FlowValidationException` is thrown

### Requirement: Existing flow semantics and runtime behavior are preserved

The graph produced SHALL have the same nodes, edges, edge statuses, start/end nodes and validation outcome,
and `Flow.execute()` semantics SHALL be unchanged for non-nested flows.

#### Scenario: Equivalent graph

- **WHEN** an existing flow definition is rebuilt with the stage-based builder
- **THEN** the resulting graph and validation result are identical to the current implementation

#### Scenario: Call-site compatibility

- **WHEN** method names (`step`/`decider`/`loop`/`endLoop`/`parallel`/`on`/`endParallel`/`onFailure*`) are kept
- **THEN** existing call sites keep the same operation names
- **AND** with `build()` moved into `EndStage`, call sites that omitted `end()` are updated in the same change
- **AND** conditional blocks gain `endBranch()` before `end()`, empty flows become `create().start().end().build()`
- **AND** `from(...)` call sites are removed
