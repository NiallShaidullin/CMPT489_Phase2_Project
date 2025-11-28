package synth.core;

import synth.cfg.CFG;
import synth.cfg.NonTerminal;
import synth.cfg.Production;

import java.util.*;

public class TopDownEnumSynthesizer implements ISynthesizer {
    private final int maxNodes;
    private final int maxDepth;

    public TopDownEnumSynthesizer() {
        this(50, 8);
    }

    public TopDownEnumSynthesizer(int maxNodes, int maxDepth) {
        this.maxNodes = Math.max(5, maxNodes);
        this.maxDepth = Math.max(1, maxDepth);
    }
    /**
     * Synthesize a program f(x, y, z) based on a context-free grammar and examples
     *
     * @param cfg      the context-free grammar
     * @param examples a list of examples
     * @return the program or null to indicate synthesis failure
     */
    @Override
    public Program synthesize(CFG cfg, List<Example> examples) {
        // Seed: AST's root is the start NonTerminal E
        ASTNode seed = hole(cfg.getStartSymbol());

        Queue<State> q = new ArrayDeque<>();
        q.add(new State(seed, 0));

        Set<String> seen = new HashSet<>();
        seen.add(serialize(seed));

        while (!q.isEmpty()) {
            State cur = q.poll();

            // If there are no NonTerminals, evaluate it on all examples
            if (isComplete(cur.root)) {
                Program cand = new Program(cur.root);
                if (isConsistent(cand, examples)) {
                    return cand;
                }
                continue;
            }

            if (countNodes(cur.root) > maxNodes || cur.depth >= maxDepth) {
                continue;
            }

            // Find the leftmost hole
            Path holePath = findLeftmostHole(cur.root);
            if (holePath == null) continue;

            NonTerminal nt = (NonTerminal) holePath.node.getSymbol();
            List<Production> prods = cfg.getProductions(nt);
            if (prods == null) continue;

            for (Production p : prods) {
                // NonTerminal arg: keep as holes
                // Terminal arg: make leaf nodes
                ASTNode expandedSubtree = buildFromProduction(p);

                ASTNode nextRoot = replaceAtPath(cur.root, holePath.indices, expandedSubtree);

                String sig = serialize(nextRoot);
                if (seen.add(sig)) {
                    q.add(new State(nextRoot, cur.depth + 1));
                }
            }
        }

        return null;
    }

    // Tree Construction
    private static ASTNode buildFromProduction(Production p) {
        // Create list of kids
        List<ASTNode> kids = new ArrayList<>();
        for (synth.cfg.Symbol arg : p.getArgumentSymbols()) {
            if (arg.isNonTerminal()) {
                kids.add(hole((NonTerminal) arg));
            } else {
                // Terminal child
                kids.add(new ASTNode(arg, Collections.emptyList()));
            }
        }
        return new ASTNode(p.getOperator(), kids);
    }

    private static ASTNode hole(NonTerminal nt) {
        return new ASTNode(nt, Collections.emptyList());
    }

    private static boolean isComplete(ASTNode n) {
        if (n.getSymbol().isNonTerminal()) return false;
        for (ASTNode c : n.getChildren()) {
            if (!isComplete(c)) return false;
        }
        return true;
    }

    private static int countNodes(ASTNode n) {
        int c = 1;
        for (ASTNode ch : n.getChildren()) c += countNodes(ch);
        return c;
    }

    private static Path findLeftmostHole(ASTNode root) {
        Deque<Path> stack = new ArrayDeque<>();
        stack.add(new Path(root, new int[0]));
        while (!stack.isEmpty()) {
            Path cur = stack.removeFirst();
            if (cur.node.getSymbol().isNonTerminal()) {
                return cur;
            }
            List<ASTNode> ch = cur.node.getChildren();
            for (int i = 0; i < ch.size(); i++) {
                int[] next = Arrays.copyOf(cur.indices, cur.indices.length + 1);
                next[next.length - 1] = i;
                stack.addLast(new Path(ch.get(i), next));
            }
        }
        return null;
    }

    private static ASTNode replaceAtPath(ASTNode root, int[] path, ASTNode replacement) {
        if (path.length == 0) return deepCopy(replacement);
        // Copy current node
        List<ASTNode> newChildren = new ArrayList<>(root.getChildren().size());
        for (ASTNode c : root.getChildren()) newChildren.add(deepCopy(c));
        ASTNode copy = new ASTNode(root.getSymbol(), newChildren);

        ASTNode parent = copy;
        for (int d = 0; d < path.length - 1; d++) {
            int idx = path[d];
            ASTNode child = parent.getChild(idx);
            List<ASTNode> childKids = new ArrayList<>(child.getChildren().size());
            for (ASTNode gc : child.getChildren()) childKids.add(deepCopy(gc));
            ASTNode childCopy = new ASTNode(child.getSymbol(), childKids);
            parent.getChildren().set(idx, childCopy);
            parent = childCopy;
        }
        parent.getChildren().set(path[path.length - 1], deepCopy(replacement));
        return copy;
    }

    private static ASTNode deepCopy(ASTNode n) {
        List<ASTNode> kids = new ArrayList<>(n.getChildren().size());
        for (ASTNode c : n.getChildren()) kids.add(deepCopy(c));
        return new ASTNode(n.getSymbol(), kids);
    }

    private static String serialize(ASTNode n) {
        StringBuilder sb = new StringBuilder();
        serializeRec(n, sb);
        return sb.toString();
    }

    private static void serializeRec(ASTNode n, StringBuilder sb) {
        sb.append(n.getSymbol().toString());
        sb.append('(');
        List<ASTNode> kids = n.getChildren();
        for (int i = 0; i < kids.size(); i++) {
            if (i > 0) sb.append(',');
            serializeRec(kids.get(i), sb);
        }
        sb.append(')');
    }

    private static boolean isConsistent(Program p, List<Example> examples) {
        for (Example ex : examples) {
            int got = Interpreter.evaluate(p, ex.getInput());
            if (got != ex.getOutput()) return false;
        }
        return true;
    }
    private static final class State {
        final ASTNode root;
        final int depth;
        State(ASTNode root, int depth) {
            this.root = root;
            this.depth = depth;
        }
    }
    private static final class Path {
        final ASTNode node;
        final int[] indices;
        Path(ASTNode node, int[] indices) {
            this.node = node;
            this.indices = indices;
        }
    }
}
