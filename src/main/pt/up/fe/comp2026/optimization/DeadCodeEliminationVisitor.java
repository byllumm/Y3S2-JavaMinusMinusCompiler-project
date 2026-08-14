package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DeadCodeEliminationVisitor extends AJmmVisitor<Set<String>, Set<String>> {

    public boolean hasMutatedTree = false;
    private Set<String> currentMethodLocalVars = new HashSet<>();

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);
        addVisit(JmmKind.BLOCK_STMT, this::visitBlockStmt);
        addVisit(JmmKind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(JmmKind.ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
        addVisit(JmmKind.IF_STMT, this::visitIfStmt);
        addVisit(JmmKind.WHILE_STMT, this::visitWhileStmt);
        addVisit(JmmKind.WHILE_STMT, this::visitWhileStmt);
        addVisit(JmmKind.DO_WHILE_STMT, this::visitWhileStmt); // Treat do-while same for liveness
        addVisit(JmmKind.VAR_REF_EXPR, this::visitVarRefExpr);
        setDefaultVisit(this::defaultVisit);
    }

    private Set<String> visitMethodDecl(JmmNode method, Set<String> dummy) {
        currentMethodLocalVars.clear();
        for (var child : method.getChildren()) {
            if (JmmKind.VAR_DECL.check(child)) {
                currentMethodLocalVars.add(child.get("name"));
            }
        }

        Set<String> liveOut = new HashSet<>();
        //children in reverse
        for (int i = method.getNumChildren() - 1; i >= 0; i--) {
            JmmNode child = method.getChild(i);
            if (!JmmKind.VAR_DECL.check(child) && !JmmKind.TYPE.check(child) && !JmmKind.PARAM.check(child)) {
                liveOut = visit(child, liveOut);
            }
        }
        return liveOut;
    }

    private Set<String> visitBlockStmt(JmmNode block, Set<String> liveOut) {
        Set<String> currentLive = new HashSet<>(liveOut);
        for (int i = block.getNumChildren() - 1; i >= 0; i--) {
            currentLive = visit(block.getChild(i), currentLive);
        }
        return currentLive;
    }

    private Set<String> visitAssignStmt(JmmNode assign, Set<String> liveOut) {
        String varName = assign.get("var");
        Set<String> currentLive = new HashSet<>(liveOut);
        
        //local variable and not live is dead
        if (currentMethodLocalVars.contains(varName) && !currentLive.contains(varName)) {
            var rhs = assign.getChild(0);
            if (hasSideEffects(rhs)) {
                JmmNode exprStmt = new JmmNodeImpl(JmmKind.EXPR_STMT);
                exprStmt.add(rhs);
                assign.replace(exprStmt);
                hasMutatedTree = true;
                // evaluate RHS because its variables will be used
                currentLive = visit(rhs, currentLive);
            } else {
                assign.replace(new JmmNodeImpl(JmmKind.BLOCK_STMT));
                hasMutatedTree = true;
                // no need to evaluate RHS cause the whole assignment is gon
            }
        } else {
            // We keep it so the variable is killed by the assignment
            currentLive.remove(varName);
            // And variables in RHS are used
            currentLive = visit(assign.getChild(0), currentLive);
        }
        return currentLive;
    }

    private Set<String> visitArrayAssignStmt(JmmNode arrayAssign, Set<String> liveOut) {
        String varName = arrayAssign.get("var");
        Set<String> currentLive = new HashSet<>(liveOut);
        
        if (currentMethodLocalVars.contains(varName) && !currentLive.contains(varName)) {
            var rhs = arrayAssign.getChild(1); //  assigned valeu
            if (hasSideEffects(rhs)) {
                JmmNode exprStmt = new JmmNodeImpl(JmmKind.EXPR_STMT);
                exprStmt.add(rhs);
                arrayAssign.replace(exprStmt);
                hasMutatedTree = true;
                currentLive = visit(rhs, currentLive);
            } else {
                arrayAssign.replace(new JmmNodeImpl(JmmKind.BLOCK_STMT));
                hasMutatedTree = true;
            }
        } else {
            //writing to an array element doesnt kill the array reference
            currentLive.add(varName); // array must be alive
            //value is used
            currentLive = visit(arrayAssign.getChild(1), currentLive);
            //index is used
            currentLive = visit(arrayAssign.getChild(0), currentLive);
        }
        return currentLive;
    }

    private Set<String> visitIfStmt(JmmNode ifNode, Set<String> liveOut) {
        Set<String> liveThen = new HashSet<>(liveOut);
        if (ifNode.getNumChildren() > 1) {
            liveThen = visit(ifNode.getChild(1), liveThen);
        }
        
        Set<String> liveElse = new HashSet<>(liveOut);
        if (ifNode.getNumChildren() > 2) {
            liveElse = visit(ifNode.getChild(2), liveElse);
        }
        
        Set<String> currentLive = new HashSet<>();
        currentLive.addAll(liveThen);
        currentLive.addAll(liveElse);
        
        // conditions in variables are used
        currentLive = visit(ifNode.getChild(0), currentLive);
        return currentLive;
    }

    private Set<String> visitWhileStmt(JmmNode whileNode, Set<String> liveOut) {
        // getting variablesin the while
        Set<String> loopUses = new HashSet<>();
        collectAllReads(whileNode, loopUses);
        
        Set<String> currentLive = new HashSet<>(liveOut);
        currentLive.addAll(loopUses);
        return currentLive;
    }

    private Set<String> visitVarRefExpr(JmmNode varRef, Set<String> liveOut) {
        Set<String> currentLive = new HashSet<>(liveOut);
        currentLive.add(varRef.get("name"));
        return currentLive;
    }

    private Set<String> defaultVisit(JmmNode node, Set<String> liveOut) {
        Set<String> currentLive = liveOut == null ? new HashSet<>() : new HashSet<>(liveOut);
        for (int i = node.getNumChildren() - 1; i >= 0; i--) {
            currentLive = visit(node.getChild(i), currentLive);
        }
        return currentLive;
    }

    private boolean hasSideEffects(JmmNode node) {
        if (JmmKind.METHOD_CALL_EXPR.check(node) || JmmKind.NEW_OBJECT_EXPR.check(node)) {
            return true;
        }
        for (var child : node.getChildren()) {
            if (hasSideEffects(child)) return true;
        }
        return false;
    }

    private void collectAllReads(JmmNode node, Set<String> reads) {
        if (JmmKind.VAR_REF_EXPR.check(node)) {
            reads.add(node.get("name"));
        }
        for (var child : node.getChildren()) {
            collectAllReads(child, reads);
        }
    }
}