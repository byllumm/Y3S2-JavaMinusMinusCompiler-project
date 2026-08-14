package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class ConstantFoldingVisitor extends AJmmVisitor<Void, Void> {

    public boolean hasMutatedTree = false;

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.BINARY_EXPR, this::visitBinaryExpr);
        addVisit(JmmKind.PARENTHESIS_EXPR, this::visitParenthesisExpr);
        addVisit(JmmKind.NEGATION_EXPR, this::visitNegationExpr);
        setDefaultVisit(this::defaultVisit);
    }

    private Void visitBinaryExpr(JmmNode expr, Void unused) {
        var left = expr.getChild(0);
        var right = expr.getChild(1);

        String opOrig = expr.get("op");
        System.out.println("Visiting BinaryExpr " + opOrig);

        // fold children
        visit(left);
        visit(right);

        // Re-fetch children in case they were replaced
        left = expr.getChild(0);
        right = expr.getChild(1);

        System.out.println("BinaryExpr after fold: left=" + left.getKind() + " right=" + right.getKind());

        if (JmmKind.INTEGER_LITERAL.check(left) && JmmKind.INTEGER_LITERAL.check(right)) {
            int l = Integer.parseInt(left.get("value"));
            int r = Integer.parseInt(right.get("value"));
            String op = expr.get("op");
            
            Integer newInt = null;
            Boolean newBool = null;
            
            switch (op) {
                case "+": newInt = l + r; break;
                case "-": newInt = l - r; break;
                case "*": newInt = l * r; break;
                case "/": if(r != 0) newInt = l / r; break; // don't fold division by zero
                case "<": newBool = l < r; break;
            }
            
            if (newInt != null) {
                var newNode = new JmmNodeImpl(JmmKind.INTEGER_LITERAL);
                newNode.put("value", String.valueOf(newInt));
                expr.replace(newNode);
                hasMutatedTree = true;
            } else if (newBool != null) {
                var newNode = new JmmNodeImpl(JmmKind.BOOLEAN_LITERAL);
                newNode.put("value", String.valueOf(newBool));
                expr.replace(newNode);
                hasMutatedTree = true;
            }
        } else if (JmmKind.BOOLEAN_LITERAL.check(left) && JmmKind.BOOLEAN_LITERAL.check(right)) {
            boolean l = Boolean.parseBoolean(left.get("value"));
            boolean r = Boolean.parseBoolean(right.get("value"));
            String op = expr.get("op");
            
            Boolean newBool = null;
            
            switch (op) {
                case "&&": newBool = l && r; break;
            }
            
            if (newBool != null) {
                var newNode = new JmmNodeImpl(JmmKind.BOOLEAN_LITERAL);
                newNode.put("value", String.valueOf(newBool));
                expr.replace(newNode);
                hasMutatedTree = true;
            }
        }
        
        return null;
    }

    private Void visitParenthesisExpr(JmmNode expr, Void unused) {
        var inner = expr.getChild(0);
        visit(inner);
        
        inner = expr.getChild(0); // Re-fetch
        
        if (JmmKind.INTEGER_LITERAL.check(inner) || JmmKind.BOOLEAN_LITERAL.check(inner)) {
            // Replace parenthesis with literal
            expr.replace(inner);
            hasMutatedTree = true;
        }
        return null;
    }

    private Void visitNegationExpr(JmmNode expr, Void unused) {
        var inner = expr.getChild(0);
        visit(inner);
        
        inner = expr.getChild(0); // Re-fetch
        
        if (JmmKind.BOOLEAN_LITERAL.check(inner)) {
            boolean val = Boolean.parseBoolean(inner.get("value"));
            var newNode = new JmmNodeImpl(JmmKind.BOOLEAN_LITERAL);
            newNode.put("value", String.valueOf(!val));
            expr.replace(newNode);
            hasMutatedTree = true;
        }
        return null;
    }

    private Void defaultVisit(JmmNode node, Void unused) {
        if (node.getKind().equals("BinaryExpr")) {
            System.out.println("BinaryExpr: " + node.get("op"));
        }
        for (var child : node.getChildren()) {
            visit(child);
        }
        return null;
    }
}
