package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

import java.lang.reflect.Type;

public class TypeCheckingVisitor extends AnalysisVisitor {

    private TypeUtils types;

    @Override
    public void buildVisitor() {

        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);
        addVisit(JmmKind.VAR_DECL, this::visitVarDecl);

        addVisit(JmmKind.THIS_EXPR, this::visitThisExpr);

        addVisit(JmmKind.UNARY_PREFIX_EXPR, this::visitExpr);
        addVisit(JmmKind.NEGATION_EXPR, this::visitExpr);

        addVisit(JmmKind.BINARY_EXPR, this::visitExpr);

        addVisit(JmmKind.ASSIGN_STMT, this::visitAssign);
        addVisit(JmmKind.ARRAY_ASSIGN_STMT, this::visitArrayAssign);
        addVisit(JmmKind.LENGTH_EXPR, this::visitLength);

        addVisit(JmmKind.ARRAY_ACCESS_EXPR, this::visitArrayAccess);
        addVisit(JmmKind.METHOD_CALL_EXPR, this::visitExpr);
        addVisit(JmmKind.IMPLICIT_CALL_EXPR, this::visitExpr);
        addVisit(JmmKind.NEW_OBJECT_EXPR, this::visitExpr);

        addVisit(JmmKind.IF_STMT,       this::visitConditionStmt);
        addVisit(JmmKind.WHILE_STMT,    this::visitConditionStmt);
        addVisit(JmmKind.DO_WHILE_STMT, this::visitDoWhileStmt);
        addVisit(JmmKind.FOR_STMT, this::visitForStmt);

        setDefaultVisit(this::defaultVisit);
    }

    private Void defaultVisit(JmmNode node, SymbolTable table) {
        for (var child : node.getChildren()) {
            visit(child, table);
        }
        return null;
    }

    private Void visitThisExpr(JmmNode thisExpr, SymbolTable table) {
        var methodNodeOpt = thisExpr.getAncestor(JmmKind.METHOD_DECL);
        
        if (methodNodeOpt.isPresent()) {
            var methodNode = methodNodeOpt.get();
            var signature = TypeUtils.with(table).getMethodDeclSignature(methodNode);
            var method = table.getMethod(signature).orElseThrow();

            if (method.isStatic()) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(thisExpr),
                        NodeUtils.getColumn(thisExpr),
                        "Cannot use 'this' inside a static method.",
                        null
                ));
            }
        }
        return null;
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // initialize TypeUtils with table
        types = TypeUtils.with(table);
        return defaultVisit(method, table);
    }

    private Void visitVarDecl(JmmNode varDecl, SymbolTable table) {
        // initialize TypeUtils globally since var declarations can trigger early outside of method bodies
        types = TypeUtils.with(table);

        // if the var declaration has an initialization expression, check if its type matches
        if (varDecl.getNumChildren() == 2) {
            var initExpr = varDecl.getChild(1);
            var initExprType = types.getExprType(initExpr);
            var varName = varDecl.get("name");
            
            var varType = types.getVarExprTypeFromName(varName, varDecl);
            if (!types.isAssignable(initExprType, varType)) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(varDecl),
                        NodeUtils.getColumn(varDecl),
                        "Cannot assign '" + initExprType.print() + "' to '" + varType.print() + "'",
                        null
                ));
            }
        }
        return null;
    }

    private Void visitExpr(JmmNode node, SymbolTable table) {

        defaultVisit(node, table);

        try {
            TypeUtils.with(table).getExprType(node);
        } catch (RuntimeException e) {

            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    e.getMessage(),
                    null
            ));
        }

        return null;
    }

    private Void visitConditionStmt(JmmNode node, SymbolTable table) {
        checkBooleanCondition(node.getChild(0), table);
        for (int i = 1; i < node.getNumChildren(); i++) {
            visit(node.getChild(i), table);
        }
        return null;
    }

    private Void visitDoWhileStmt(JmmNode node, SymbolTable table) {
        visit(node.getChild(0), table);
        checkBooleanCondition(node.getChild(1), table);
        return null;
    }

    private Void visitForStmt(JmmNode node, SymbolTable table) {
        boolean hasInit   = node.getAttributes().contains("initVar");
        boolean hasUpdate = node.getAttributes().contains("updateVar");

        // Chekc if the for loops "optional" init and update expressions are present
        // Depending on the number of expressions present the number of children nodes can vary
        int numChildren = node.getNumChildren();

        int optionalExprs = numChildren - 1;
        int expectedOptional = (hasInit ? 1 : 0) + (hasUpdate ? 1 : 0);

        // If optionalExprs > expectedOptional, the condition expr is present
        boolean hasCond = optionalExprs > expectedOptional;

        int childIndex = 0;

        // Check init assignment
        if (hasInit) {
            var initVarName  = node.get("initVar");
            var initExpr     = node.getChild(childIndex);

            visit(initExpr, table);

            var initVarType  = types.getVarExprTypeFromName(initVarName, node);
            var initExprType = types.getExprType(initExpr);

            if (!types.isAssignable(initExprType, initVarType)) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(initExpr),
                        NodeUtils.getColumn(initExpr),
                        "Cannot assign '" + initExprType.print() + "' to '" + initVarType.print() + "' in for-loop init",
                        null
                ));
            }
            childIndex++;
        }

        int condIndex = -1; //
        if (hasCond) {
            condIndex = childIndex;
            checkBooleanCondition(node.getChild(condIndex), table);
            childIndex++;
        }

        // Check update assignment
        if (hasUpdate) {
            var updateVarName  = node.get("updateVar");
            var updateExpr     = node.getChild(childIndex);
            var updateVarType  = types.getVarExprTypeFromName(updateVarName, node);
            var updateExprType = types.getExprType(updateExpr);

            if (!types.isAssignable(updateExprType, updateVarType)) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(updateExpr),
                        NodeUtils.getColumn(updateExpr),
                        "Cannot assign '" + updateExprType.print() + "' to '" + updateVarType.print() + "' in for-loop update",
                        null
                ));
            }
            childIndex++;
        }

        for (int i = 0; i < numChildren; i++) {
            if (i == condIndex) continue; // skip condition, already handled by checkBooleanCondition
            visit(node.getChild(i), table);
        }

        return null;
    }

    private void checkBooleanCondition(JmmNode condition, SymbolTable table) {

        visit(condition, table);

        try {
            var condType = types.getExprType(condition);

            if (!condType.equals(JmmPrimitiveType.BOOLEAN)) {
                var message = String.format(
                        "Condition must be of type 'boolean', but got '" + condType.print() + "'"
                );
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(condition),
                        NodeUtils.getColumn(condition),
                        message,
                        null
                ));
            }
        } catch (RuntimeException e) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(condition),
                    NodeUtils.getColumn(condition),
                    e.getMessage(),
                    null
            ));
        }
    }

    private Void visitAssign(JmmNode assign, SymbolTable table) {

        var typeUtils = TypeUtils.with(table);

        var varName = assign.get("var");
        var valueExpr = assign.getChild(0);

        visit(valueExpr, table);

        var varType = typeUtils.getVarExprTypeFromName(varName, assign);
        var valueType = typeUtils.getExprType(valueExpr);

        if (!typeUtils.isAssignable(valueType, varType)) {
            var message = String.format(
                    "Cannot assign '%s' to '%s'",
                    valueType.print(),
                    varType.print()
            );

            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(assign),
                    NodeUtils.getColumn(assign),
                    message,
                    null
            ));
        }

        return null;
    }

    private Void visitArrayAssign(JmmNode assign, SymbolTable table) {

        defaultVisit(assign, table);

        var typeUtils = TypeUtils.with(table);

        var varName = assign.get("var");

        var arrayType = typeUtils.getVarExprTypeFromName(varName, assign);

        if (!arrayType.isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(assign),
                    NodeUtils.getColumn(assign),
                    "Variable '" + varName + "' is not an array",
                    null
            ));

            return null;
        }

        int numIndices = assign.getNumChildren() - 1;

        for (int i = 0; i < numIndices; i++) {
            var indexExpr = assign.getChild(i);
            var indexType = typeUtils.getExprType(indexExpr);

            if (!indexType.isPrimitive() || !indexType.print().equals("int")) {
                addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(indexExpr),
                        NodeUtils.getColumn(indexExpr),
                        "Array index must be an integer, got '" + indexType.print() + "'",
                        null
                ));
            }
        }

        //the value is in the last child
        var valueExpr = assign.getChild(numIndices);
        var valueType = typeUtils.getExprType(valueExpr);

        //chekc the return type
        var jmmArrayType = (JmmArrayType) arrayType;
        int declaredDims = jmmArrayType.dimension();

        JmmType expectedType;

        if (numIndices > declaredDims) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(assign),
                    NodeUtils.getColumn(assign),
                    "Too many dimensions in array access",
                    null
            ));

            return null;
        }

        else if (numIndices == declaredDims) {
            expectedType = jmmArrayType.itemType();
        }

        else {
            expectedType = new JmmArrayType(jmmArrayType.itemType(), declaredDims - numIndices);
        }

        if (!typeUtils.isAssignable(valueType, expectedType)) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(assign),
                    NodeUtils.getColumn(assign),
                    "Cannot assign '" + valueType.print() + "' to an array element of type '" + expectedType.print() + "'",
                    null
            ));
        }

        return null;
    }

    private Void visitLength(JmmNode lengthExpr, SymbolTable table) {
        defaultVisit(lengthExpr, table);

        var typeUtils = TypeUtils.with(table);

        var targetExpr = lengthExpr.getChild(0);
        var targetType = typeUtils.getExprType(targetExpr);

        if(!targetType.isArray()) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(lengthExpr),
                    NodeUtils.getColumn(lengthExpr),
                    "Cannot request the length of a non-array type. Got '" + targetType.print() + "'",
                    null
            ));
        }

        return null;
    }

    private Void visitArrayAccess(JmmNode node, SymbolTable table) {
        defaultVisit(node, table);

        var arrayTarget = node.getChild(0);

        //check if we get initializations like new int[0][][1] that are invalid
        if (arrayTarget.getKind() == JmmKind.NEW_ARRAY_EXPR) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    "Invalid array dimension specification, since we cannot specify a dimension size after an empty dimension",
                    null
            ));
        }

        //check if it is an array and the index is a valid int
        try {
            TypeUtils.with(table).getExprType(node);
        } catch (RuntimeException e) {
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    e.getMessage(),
                    null
            ));
        }

        return null;
    }


}