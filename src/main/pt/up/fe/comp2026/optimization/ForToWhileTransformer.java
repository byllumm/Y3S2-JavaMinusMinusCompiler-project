package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

public class ForToWhileTransformer extends AJmmVisitor<Void, Void> {
    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.FOR_STMT, this::visitForStmt);
        setDefaultVisit(this::defaultVisit);
    }

    private Void visitForStmt(JmmNode node, Void unused) {

        //optional
        boolean hasInit = node.getOptional("initVar").isPresent();
        boolean hasUpdate = node.getOptional("updateVar").isPresent();

        int numChildren = node.getNumChildren();
        boolean hasCond = forHasCondition(node, hasInit, hasUpdate);

        //get the child correspondent
        int i = 0;
        JmmNode initExpr = hasInit ? node.getChild(i++) : null; //first child
        JmmNode condition = hasCond ? node.getChild(i++) : null;
        JmmNode updateExpr = hasUpdate ? node.getChild(i) : null;
        JmmNode body = node.getChild(numChildren - 1); //last one

        // BLOCK
        JmmNode block = new JmmNodeImpl(JmmKind.BLOCK_STMT);

        //init: i = <expr>
        if (hasInit) {
            JmmNode initAssign = new JmmNodeImpl(JmmKind.ASSIGN_STMT);
            initAssign.put("var", node.get("initVar"));
            initAssign.add(initExpr);
            block.add(initAssign);
        }

        //while
        JmmNode whileNode = new JmmNodeImpl(JmmKind.WHILE_STMT);
        if (hasCond) {
            whileNode.add(condition);
        }

        else {
            JmmNode trueLiteral = new JmmNodeImpl(JmmKind.BOOLEAN_LITERAL);
            trueLiteral.put("value", "true");
            whileNode.add(trueLiteral);
        }

        //while body
        JmmNode whileBody = new JmmNodeImpl(JmmKind.BLOCK_STMT);

        // original body
        if (body.getKind() == JmmKind.BLOCK_STMT) {
            for (var stmt : body.getChildren()) {
                whileBody.add(stmt);
            }
        } else {
            whileBody.add(body);
        }

        // update: i = <expr>
        if (hasUpdate) {
            JmmNode updateAssign = new JmmNodeImpl(JmmKind.ASSIGN_STMT);
            updateAssign.put("var", node.get("updateVar"));
            updateAssign.add(updateExpr);
            whileBody.add(updateAssign);
        }

        whileNode.add(whileBody);
        block.add(whileNode);

        node.replace(block);

        return null;
    }

    private Void defaultVisit(JmmNode node, Void unused) {
        for (var child : node.getChildren()) {
            visit(child);
        }
        return null;
    }

    private boolean forHasCondition(JmmNode node, boolean hasInit, boolean hasUpdate) {
        int clauseCount  = node.getNumChildren() - 1; //dont take the body into consideration

        //since we dont have clauses for the cond, we check if we have init and update clause
        int knownClauses = (hasInit ? 1 : 0) + (hasUpdate ? 1 : 0);
        boolean hasCondition = clauseCount > knownClauses; //if the number of counted classes if bigger than the known, we have a cond

        return hasCondition;
    }
}
