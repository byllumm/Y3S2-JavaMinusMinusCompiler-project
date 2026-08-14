package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

public class DoWhileToWhileTransformer extends AJmmVisitor<Void, Void> {

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.DO_WHILE_STMT, this::visitDoWhile);
        setDefaultVisit(this::defaultVisit);
    }

    private Void visitDoWhile(JmmNode node, Void unused) {

        JmmNode body = node.getChild(0);
        JmmNode condition = node.getChild(1);

        JmmNode parentBlock = new JmmNodeImpl(JmmKind.BLOCK_STMT);

        if (body.getKind().equals(JmmKind.BLOCK_STMT.toString())) {
            for (JmmNode child : body.getChildren()) {
                parentBlock.add(deepCopy(child));
            }
        } else {
            parentBlock.add(deepCopy(body));
        }

        JmmNode whileNode = new JmmNodeImpl(JmmKind.WHILE_STMT);
        whileNode.add(deepCopy(condition));

        whileNode.add(deepCopy(body));

        parentBlock.add(whileNode);

        node.replace(parentBlock);

        return null;
    }

    // duplicates a node, its attributes, and all its children.
    private JmmNode deepCopy(JmmNode node) {
        JmmNode copy = new JmmNodeImpl(node.getKind());

        for (String attr : node.getAttributes()) {
            copy.put(attr, node.get(attr));
        }

        for (JmmNode child : node.getChildren()) {
            copy.add(deepCopy(child));
        }

        return copy;
    }

    private Void defaultVisit(JmmNode node, Void unused) {
        for (var child : node.getChildren()) {
            visit(child);
        }
        return null;
    }
}
