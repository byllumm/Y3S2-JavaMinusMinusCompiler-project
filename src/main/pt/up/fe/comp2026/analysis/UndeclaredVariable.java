package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class UndeclaredVariable extends AnalysisVisitor {
    private MethodSymbol currentMethod;

    @Override
    public void buildVisitor() { //used to configure the visitor
        //tells the visitor that when it finds METHOD_DECL, it calls the visitMethodDecl function
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);

        //same thing but with VAR_REF_EXPR and visitVarRefExpr
        addVisit(JmmKind.VAR_REF_EXPR, this::visitVarRefExpr);

        addVisit(JmmKind.ASSIGN_STMT, this::visitAssignStmt);

        addVisit(JmmKind.ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
    }

    private boolean isDeclared(String name, SymbolTable table) {
        if (currentMethod.getLocalVariable(name).isPresent())
            return true;

        if (currentMethod.getParameter(name).isPresent())
            return true;

        if (table.getField(name).isPresent()) {
            if (currentMethod.isStatic()) {
                return false;
            }
            return true;
        }

        //added so we check if is the name of the class itself (when we declare the class and use it inside)
        if (name.equals(table.getClassName())) {
            return true;
        }

        //added so we check if the name matches an imported class
        for (String import_ : table.getImports()) {
            if (import_.equals(name) || import_.endsWith("." + name)) {
                return true;
            }
        }

        return false;
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        var signature = TypeUtils.with(table).getMethodDeclSignature(method); //used to identify the method

        //we have the signature, so now we go to the symbol table to get more info and if it exists stores it
        currentMethod = table.getMethod(signature).orElseThrow();
        return null;
    }

    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        var varRefName = varRefExpr.get("name");

        if (isDeclared(varRefName, table))
            return null;

        //if we don´t find any, error
        var message = String.format("Variable '%s' does not exist.", varRefName);
        addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(varRefExpr),
                NodeUtils.getColumn(varRefExpr), message, null)
        );

        return null;
    }


    private Void visitAssignStmt(JmmNode assign, SymbolTable table) {
        var varName = assign.get("var");

        if (isDeclared(varName, table))
            return null;

        var message = String.format("Variable '%s' does not exist.", varName);

        addReport(Report.newError(Stage.SEMANTIC, NodeUtils.getLine(assign),
                NodeUtils.getColumn(assign), message, null)
        );
        return null;
    }

    private Void visitArrayAssignStmt(JmmNode assign, SymbolTable table) {
        var varName = assign.get("var");

        if (isDeclared(varName, table))
            return null;

        var message = String.format("Variable '%s' does not exist.", varName);

        addReport(Report.newError(
                Stage.SEMANTIC,
                NodeUtils.getLine(assign),
                NodeUtils.getColumn(assign),
                message,
                null)
        );

        return null;
    }
}
