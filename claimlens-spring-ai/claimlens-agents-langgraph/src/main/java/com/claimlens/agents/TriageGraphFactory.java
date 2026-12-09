package com.claimlens.agents;

import com.claimlens.agents.node.ActionNode;
import com.claimlens.agents.node.ApprovalGateNode;
import com.claimlens.agents.node.EnrichNode;
import com.claimlens.agents.node.IntakeNode;
import com.claimlens.agents.node.ReviewNode;
import com.claimlens.agents.node.ValidateNode;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphRepresentation;
import org.bsc.langgraph4j.StateGraph;

import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * Builds the triage workflow as a LangGraph4j state graph:
 *
 * <pre>
 * START ─┬─(fresh run)→ intake → enrich → validate → review → approvalGate → END
 *        └─(human decision)→ action → END
 * </pre>
 *
 * The approval gate is the human-in-the-loop seam: a normal run ends with
 * every claim parked as AWAITING_APPROVAL; a human decision re-enters the
 * same graph, and the START conditional edge routes it straight to the
 * action node — the same shape as the Python edition.
 */
public final class TriageGraphFactory {

    public static final String INTAKE = "intake";
    public static final String ENRICH = "enrich";
    public static final String VALIDATE = "validate";
    public static final String REVIEW = "review";
    public static final String APPROVAL_GATE = "approval_gate";
    public static final String ACTION = "action";

    private final TriageDeps deps;

    public TriageGraphFactory(TriageDeps deps) {
        this.deps = deps;
    }

    public StateGraph<TriageState> stateGraph() throws Exception {
        StateGraph<TriageState> graph = new StateGraph<>(TriageState.channels(), TriageState::new);
        graph.addNode(INTAKE, node_async(new IntakeNode(deps)));
        graph.addNode(ENRICH, node_async(new EnrichNode(deps)));
        graph.addNode(VALIDATE, node_async(new ValidateNode(deps)));
        graph.addNode(REVIEW, node_async(new ReviewNode(deps)));
        graph.addNode(APPROVAL_GATE, node_async(new ApprovalGateNode(deps)));
        graph.addNode(ACTION, node_async(new ActionNode(deps)));

        graph.addConditionalEdges(START,
                edge_async(state -> state.decision() == null || state.decision().isBlank()
                        ? INTAKE : ACTION),
                Map.of(INTAKE, INTAKE, ACTION, ACTION));
        graph.addEdge(INTAKE, ENRICH);
        graph.addEdge(ENRICH, VALIDATE);
        graph.addEdge(VALIDATE, REVIEW);
        graph.addEdge(REVIEW, APPROVAL_GATE);
        graph.addEdge(APPROVAL_GATE, END);
        graph.addEdge(ACTION, END);
        return graph;
    }

    public CompiledGraph<TriageState> compile() throws Exception {
        return stateGraph().compile();
    }

    /** The graph as a Mermaid diagram, generated from the live graph definition. */
    public String mermaidDiagram() throws Exception {
        return stateGraph().getGraph(GraphRepresentation.Type.MERMAID, "ClaimLens Triage Graph").content();
    }
}
