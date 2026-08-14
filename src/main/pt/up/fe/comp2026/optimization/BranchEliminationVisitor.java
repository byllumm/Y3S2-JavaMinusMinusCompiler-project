package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class BranchEliminationVisitor extends AJmmVisitor<Void, Void> {

    public boolean hasMutatedTree = false;

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.IF_STMT, this::visitIfStmt);
        addVisit(JmmKind.WHILE_STMT, this::visitWhileStmt);
        setDefaultVisit(this::defaultVisit);
    }

    private Void visitIfStmt(JmmNode ifNode, Void unused) {
        // recursively visit children to simplify inside first
        visit(ifNode.getChild(0));
        
        var condition = ifNode.getChild(0);
        if (JmmKind.BOOLEAN_LITERAL.check(condition)) {
            String val = condition.get("value");
            if ("true".equals(val)) {
                // replace with then block (child 1)
                JmmNode thenBlock = ifNode.getChild(1);
                ifNode.replace(thenBlock);
                hasMutatedTree = true;
            } else if ("false".equals(val)) {
                // replace with else block (child 2) or empty
                if (ifNode.getNumChildren() > 2) {
                    JmmNode elseBlock = ifNode.getChild(2);
                    ifNode.replace(elseBlock);
                } else {
                    ifNode.replace(new JmmNodeImpl(JmmKind.BLOCK_STMT));
                }
                hasMutatedTree = true;
            }
        }
        
        if (!hasMutatedTree) {
            for (var child : ifNode.getChildren()) {
                visit(child);
            }
        }
        return null;
    }

    private Void visitWhileStmt(JmmNode whileNode, Void unused) {
        visit(whileNode.getChild(0));
        
        var condition = whileNode.getChild(0);
        if (JmmKind.BOOLEAN_LITERAL.check(condition)) {
            String val = condition.get("value");
            if ("false".equals(val)) {
                whileNode.replace(new JmmNodeImpl(JmmKind.BLOCK_STMT));
                hasMutatedTree = true;
            }
        }
        
        if (!hasMutatedTree) {
            for (var child : whileNode.getChildren()) {
                visit(child);
            }
        }
        return null;
    }

    private Void defaultVisit(JmmNode node, Void unused) {
        for (var child : node.getChildren()) {
            visit(child);
        }
        return null;
    }
}