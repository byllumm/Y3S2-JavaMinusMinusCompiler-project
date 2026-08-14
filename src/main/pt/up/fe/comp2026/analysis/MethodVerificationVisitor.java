package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class MethodVerificationVisitor extends AnalysisVisitor {

    @Override
    public void buildVisitor() {
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);
        addVisit(JmmKind.RETURN_STMT, this::visitReturnStmt);
        setDefaultVisit(this::defaultVisit);
    }

    private Void defaultVisit(JmmNode node, SymbolTable table) {
        for (var child: node.getChildren()) {
            visit(child, table);
        }
        return null;
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        var types = TypeUtils.with(table);
        var signature = types.getMethodDeclSignature(method);
        var expectedType = table.getMethod(signature).orElseThrow().returnType();
        boolean isVoid = expectedType.print().equals("void");

        if (!isVoid) {

            if (!guaranteesReturn(method)) {
                addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(method), NodeUtils.getColumn(method), "Method '" + signature.name() + "' must return a result of type '" + expectedType.print() + "'.", null));
            }
        }
        return defaultVisit(method, table);
    }

    private Void visitReturnStmt(JmmNode retStmt, SymbolTable table) {
        var typeUtils = TypeUtils.with(table);

        var methodNode = retStmt.getAncestor(JmmKind.METHOD_DECL).orElseThrow();
        var signature = typeUtils.getMethodDeclSignature(methodNode);
        var expectedType = table.getMethod(signature).orElseThrow().returnType();

        boolean isVoid = expectedType.print().equals("void");
        boolean hasExpression = retStmt.getNumChildren() > 0;

        if (isVoid && hasExpression) {
            addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(retStmt), NodeUtils.getColumn(retStmt), "Cannot return a value from a void method.", null));
            return null;
        }

        if (!isVoid && hasExpression) {
            try {
                var expr = retStmt.getChild(0);

                visit(expr, table);

                var actualType = typeUtils.getExprType(expr);

                if (!typeUtils.isAssignable(actualType, expectedType)) {
                    addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(retStmt), NodeUtils.getColumn(retStmt), "Incompatible return type. Expected '" + expectedType.print() + "' but got '" + actualType.print() + "'.", null));
                }
            }
            catch (RuntimeException e) {
                addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(retStmt), NodeUtils.getColumn(retStmt), e.getMessage(), null));
            }
        }

        if (!isVoid && !hasExpression) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(retStmt),
                    NodeUtils.getColumn(retStmt),
                    "Missing return expression for method returning '" + expectedType.print() + "'.",
                    null
            ));
            return null;
        }
        return null;
    }

    private boolean guaranteesReturn(JmmNode node) {

        if (JmmKind.RETURN_STMT.check(node)) {
            return true;
        }

        if (JmmKind.IF_STMT.check(node)) {
            if (node.getNumChildren() == 3) {
                var ifBranch = node.getChild(1);
                var elseBranch = node.getChild(2);
                return guaranteesReturn(ifBranch) && guaranteesReturn(elseBranch);
            }
            return false;
        }

        if (JmmKind.METHOD_DECL.check(node) || JmmKind.BLOCK_STMT.check(node)) {
            for (var child : node.getChildren()) {
                if (guaranteesReturn(child)) {
                    return true;
                }
            }
        }

        return false;
    }
}
