package pt.up.fe.comp2026.optimization;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class ConstantPropagationVisitor extends AJmmVisitor<Map<String, String>, Void> {

    public boolean hasMutatedTree = false;

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);
        addVisit(JmmKind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(JmmKind.ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
        addVisit(JmmKind.VAR_REF_EXPR, this::visitVarRefExpr);
        addVisit(JmmKind.WHILE_STMT, this::visitWhileStmt);
        addVisit(JmmKind.DO_WHILE_STMT, this::visitWhileStmt);
        addVisit(JmmKind.IF_STMT, this::visitIfStmt);
        
        setDefaultVisit(this::defaultVisit);
    }

    private Void visitMethodDecl(JmmNode method, Map<String, String> unused) {
        Map<String, String> constants = new HashMap<>();
        for (var child : method.getChildren()) {
            visit(child, constants);
        }
        return null;
    }

    private Void visitAssignStmt(JmmNode assign, Map<String, String> constants) {
        // visit RHS
        var expr = assign.getChild(0);
        visit(expr, constants);

        // Check if RHS is a constant literal
        String varName = assign.get("var");
        
        // Re-fetch child as it might have been replaced
        expr = assign.getChild(0);
        if (JmmKind.INTEGER_LITERAL.check(expr)) {
            constants.put(varName, expr.get("value"));
        } else if (JmmKind.BOOLEAN_LITERAL.check(expr)) {
            constants.put(varName, expr.get("value"));
        } else {
            // Not literal
            constants.remove(varName);
        }
        return null;
    }

    private Void visitArrayAssignStmt(JmmNode assign, Map<String, String> constants) {
        for (var child : assign.getChildren()) {
            visit(child, constants);
        }
        return null;
    }

    private Void visitWhileStmt(JmmNode branch, Map<String, String> constants) {
        Set<String> assignedVars = getAssignedVariables(branch.getChild(1));
        // Remove variables assigned in loop before visiting condition and body
        // we don't know how many times the loop executed
        for (String varName : assignedVars) {
            constants.remove(varName);
        }
        for (var child : branch.getChildren()) {
             visit(child, constants);
        }
        return null;
    }

    private Void visitIfStmt(JmmNode ifNode, Map<String, String> constants) {
        // visit condition first
        visit(ifNode.getChild(0), constants);
        
        // visit then_block with a copy of constants
        Map<String, String> trueConstants = new HashMap<>(constants);
        if (ifNode.getNumChildren() > 1) {
            visit(ifNode.getChild(1), trueConstants);
        }
        
        // visit else_block with a copy
        Map<String, String> falseConstants = new HashMap<>(constants);
        if (ifNode.getNumChildren() > 2) {
            visit(ifNode.getChild(2), falseConstants);
        }
        
        // after if, any variable assigned in either branch must be invalidated
        Set<String> assignedVars = getAssignedVariables(ifNode);
        for (String varName : assignedVars) {
            constants.remove(varName);
        }
        return null;
    }

    private Void visitVarRefExpr(JmmNode varRef, Map<String, String> constants) {
        String varName = varRef.get("name");
        
        if (constants.containsKey(varName)) {
            String val = constants.get(varName);
            JmmNode newNode;
            if (val.equals("true") || val.equals("false")) {
                newNode = new JmmNodeImpl(JmmKind.BOOLEAN_LITERAL);
                newNode.put("value", val);
            } else {
                newNode = new JmmNodeImpl(JmmKind.INTEGER_LITERAL);
                newNode.put("value", val);
            }
            
            varRef.replace(newNode);
            hasMutatedTree = true;
        }
        return null;
    }

    private Void defaultVisit(JmmNode node, Map<String, String> constants) {
        for (var child : node.getChildren()) {
            visit(child, constants);
        }
        return null;
    }

    private Set<String> getAssignedVariables(JmmNode node) {
        Set<String> assigned = new HashSet<>();
        for (var child : node.getChildren()) {
            if (JmmKind.ASSIGN_STMT.check(child) || JmmKind.ARRAY_ASSIGN_STMT.check(child)) {
                if (child.hasAttribute("var")) {
                    assigned.add(child.get("var"));
                }
            }
            assigned.addAll(getAssignedVariables(child));
        }
        return assigned;
    }
}
