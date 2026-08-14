package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.ast.AccessType;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Generates OLLIR code from JmmNodes that are expressions.
 */
public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";

    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;

    private MethodSymbol currentMethod;

    public OllirExprGeneratorVisitor(SymbolTable table, OptUtils ollirTypes) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = ollirTypes; // We need to pass ollirTypes, to ensure labels are unique
    }


    @Override
    protected void buildVisitor() {
        addVisit(VAR_REF_EXPR, this::visitVarRef);
        addVisit(BINARY_EXPR, this::visitBinExpr);
        addVisit(INTEGER_LITERAL, this::visitInteger);
        addVisit(BOOLEAN_LITERAL, this::visitBoolean);
        addVisit(NEW_OBJECT_EXPR, this::visitNewObject);
        addVisit(METHOD_CALL_EXPR, this::visitMethodCall);
        addVisit(NEW_ARRAY_EXPR, this::visitNewArrayExpr);
        addVisit(ARRAY_INIT_EXPR, this::visitArrayInitExpr);
        addVisit(ARRAY_ACCESS_EXPR, this::visitArrayAccessExpr);
        addVisit(LENGTH_EXPR, this::visitArrayLengthExpr);
        addVisit(THIS_EXPR, this::visitThis);
        addVisit(NEGATION_EXPR, this::visitNegation);
        addVisit(UNARY_PREFIX_EXPR, this::visitUnaryPrefix);
        addVisit(PARENTHESIS_EXPR, this::visitParenthesis);
        addVisit(IMPLICIT_CALL_EXPR, this::visitImplicitCallExpr);
    }

    public void setCurrentMethod(MethodSymbol method) {
        this.currentMethod = method;
    }

    private OllirExprResult visitInteger(JmmNode node, Void unused) {
        var intType = TypeUtils.intType();
        String ollirIntType = ollirTypes.toOllirType(intType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }

    private OllirExprResult visitBoolean(JmmNode node, Void unused) {
        String value = node.get("value").equals("true") ? "1" : "0";
        String code = value + ".bool";
        return new OllirExprResult(code);
    }


    private OllirExprResult visitBinExpr(JmmNode node, Void unused) {
        var op = node.get("op");

        if (op.equals("&&")) return visitAndExpr(node);
        if (op.equals("||")) return visitOrExpr(node);

        //if comparison is between .i32 the result is .bool
        if (op.equals("<") || op.equals(">") || op.equals("<=") || op.equals(">=") || op.equals("==") || op.equals("!=")) {
            return visitComparisonExpr(node, op);
        }

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();

        // code to compute the children
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        // code to compute self
        JmmType resType = types.getExprType(node);
        String resOllirType = ollirTypes.toOllirType(resType);
        String code = ollirTypes.nextTemp() + resOllirType;

        computation.append(code).append(SPACE)
                .append(ASSIGN).append(resOllirType).append(SPACE)
                .append(lhs.getCode()).append(SPACE)
                .append(op).append(resOllirType).append(SPACE)
                .append(rhs.getCode()).append(END_STMT);

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitComparisonExpr(JmmNode node, String op) {
        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        //i32 for int comparisons
        JmmType operandType = types.getExprType(node.getChild(0));
        String operandOllirType = ollirTypes.toOllirType(operandType);

        String tmp = ollirTypes.nextTemp() + ".bool";

        computation.append(tmp).append(SPACE)
                .append(ASSIGN).append(".bool").append(SPACE)
                .append(lhs.getCode()).append(SPACE)
                .append(op).append(operandOllirType).append(SPACE)
                .append(rhs.getCode()).append(END_STMT);

        return new OllirExprResult(tmp, computation);
    }


    private OllirExprResult visitAndExpr(JmmNode node) {
        String labelId = ollirTypes.nextLabel();

        String trueLabel = "rhs_and_" + labelId;
        String endLabel  = "end_and_"  + labelId;

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        String temp = ollirTypes.nextTemp() + ".bool";

        StringBuilder computation = new StringBuilder();
        computation.append(lhs.getComputation());

        //if lhs is true, evaluate rhs
        computation.append("if (")
                .append(lhs.getCode())
                .append(") goto ")
                .append(trueLabel)
                .append(";\n");

        //first is false, so we ignore the rest
        computation.append(temp)
                .append(SPACE)
                .append(ASSIGN)
                .append(".bool 0.bool")
                .append(END_STMT);
        computation.append("goto ").append(endLabel).append(";\n");

        //first is true, so we need to evaluate the rest
        computation.append(trueLabel).append(":\n");
        computation.append(rhs.getComputation());
        computation.append(temp)
                .append(SPACE)
                .append(ASSIGN)
                .append(".bool ")
                .append(rhs.getCode())
                .append(END_STMT);

        computation.append(endLabel).append(":\n");

        return new OllirExprResult(temp, computation);
    }

    private OllirExprResult visitOrExpr(JmmNode node) {
        String labelId = ollirTypes.nextLabel();

        String trueLabel = "rhs_or_" + labelId;
        String endLabel  = "end_or_"  + labelId;

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        String temp = ollirTypes.nextTemp() + ".bool";

        StringBuilder computation = new StringBuilder();
        computation.append(lhs.getComputation());

        //if lhs is already true we skip rhs because the result will be true
        computation.append("if (").
                append(lhs.getCode())
                .append(") goto ")
                .append(trueLabel)
                .append(";\n");

        //first is false, so we need to check the rest
        computation.append(rhs.getComputation());
        computation.append(temp)
                .append(SPACE)
                .append(ASSIGN)
                .append(".bool ")
                .append(rhs.getCode())
                .append(END_STMT);
        computation.append("goto ").append(endLabel).append(";\n");

        //first is true, so we need dont need to evaluate the rest
        computation.append(trueLabel).append(":\n");
        computation.append(temp)
                .append(SPACE)
                .append(ASSIGN)
                .append(".bool 1.bool")
                .append(END_STMT);

        computation.append(endLabel).append(":\n");

        return new OllirExprResult(temp, computation);
    }

    private OllirExprResult visitVarRef(JmmNode node, Void unused) {

        var id = ollirTypes.sanitizeId(node.get("name"));
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        boolean isLocal = currentMethod.getLocalVariable(id).isPresent();
        boolean isParam = currentMethod.getParameter(id).isPresent();
        boolean isField = table.getFields().stream().anyMatch(v -> v.name().equals(id));

        if (isField && !isLocal && !isParam) {

            String temp = ollirTypes.nextTemp();

            String computation = temp + ollirType +
                    " :=" + ollirType +
                    " getfield(this, " + id + ollirType + ")" + ollirType +
                    ";\n";

            return new OllirExprResult(temp + ollirType, computation);
        }


        String code = id + ollirType;

        return new OllirExprResult(code);

    }

    private OllirExprResult visitNewObject(JmmNode node, Void unused) {
        String className = node.get("className");

        String tmp = ollirTypes.nextTemp();
        String ollirType = "." + className;

        StringBuilder computation = new StringBuilder();

        List<String> argCodes = new ArrayList<>();
        for (JmmNode argNode: node.getChildren()) {
            var argResult = visit(argNode);
            computation.append(argResult.getComputation());
            argCodes.add(argResult.getCode());
        }

        computation.append(tmp)
                .append(ollirType)
                .append(":=")
                .append(ollirType)
                .append(" new(")
                .append(className)
                .append(")")
                .append(ollirType)
                .append(";\n");

        computation.append("invokespecial(")
                .append(tmp).append(ollirType)
                .append(", \"<init>\"");

        for (String argCode : argCodes) {
            computation.append(", ").append(argCode);
        }

        computation.append(").V;\n");

        return new OllirExprResult(tmp + ollirType, computation);
    }

    private OllirExprResult visitThis(JmmNode node, Void unused) {

        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        return new OllirExprResult("this" + ollirType);
    }

    private OllirExprResult visitNewArrayExpr(JmmNode node, Void unused) {

        StringBuilder computation = new StringBuilder();

        var sizes = node.getChildren().stream().map(child -> {
                            var res = visit(child);
                            computation.append(res.getComputation());
                            return res.getCode();
                        }).collect(Collectors.joining(", "));

        String tmp = ollirTypes.nextTemp();
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        computation.append(tmp).append(ollirType)
                .append(" :=").append(ollirType)
                .append(" new(array, ")
                .append(sizes)
                .append(")").append(ollirType)
                .append(";\n");

        return new OllirExprResult(tmp + ollirType, computation);
    }

    private OllirExprResult visitArrayInitExpr(JmmNode node, Void unused) {
        var elements = node.getChildren();
        int size = elements.size();

        StringBuilder computation = new StringBuilder();


        String tmp = ollirTypes.nextTemp();
        String ollirType = ".array.i32";

        computation.append(tmp).append(ollirType)
                .append(" :=").append(ollirType)
                .append(" new(array, ")
                .append(size).append(".i32")
                .append(")").append(ollirType)
                .append(";\n");

        // Storing each element
        for (int i = 0; i < size; i++) {
            var elemResult = visit(elements.get(i));
            computation.append(elemResult.getComputation());

            computation.append(tmp).append(ollirType)
                    .append("[").append(i).append(".i32]")
                    .append(".i32")
                    .append(" :=.i32 ")
                    .append(elemResult.getCode())
                    .append(";\n");
        }

        return new OllirExprResult(tmp + ollirType, computation);
    }

    private OllirExprResult visitArrayAccessExpr(JmmNode node, Void unused) {
        var array = visit(node.getChild(0));
        var index = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();
        computation.append(array.getComputation());
        computation.append(index.getComputation());


        JmmType exprType = types.getExprType(node);
        String elemOllirType = ollirTypes.toOllirType(exprType);

        String tmp = ollirTypes.nextTemp() + elemOllirType;

        computation.append(tmp)
                .append(" :=").append(elemOllirType)
                .append(" ")
                .append(array.getCode())
                .append("[").append(index.getCode()).append("]")
                .append(elemOllirType)
                .append(";\n");

        return new OllirExprResult(tmp, computation);
    }

    private OllirExprResult visitArrayLengthExpr(JmmNode node, Void unused) {
        var array = visit(node.getChild(0));

        StringBuilder computation = new StringBuilder();
        computation.append(array.getComputation());

        String tmp = ollirTypes.nextTemp();
        String ollirType = ".i32";

        computation.append(tmp).append(ollirType)
                .append(" :=").append(ollirType)
                .append(" arraylength(")
                .append(array.getCode())
                .append(")").append(ollirType)
                .append(";\n");

        return new OllirExprResult(tmp + ollirType, computation);
    }

    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {

        String methodName = node.get("method");
        JmmNode callerNode = node.getChild(0);
        boolean isStatic = isStatic(node);

        var caller = visit(callerNode);

        StringBuilder computation = new StringBuilder();
        computation.append(caller.getComputation());

        var args = node.getChildren().subList(1, node.getNumChildren());

        String callerTypeName;
        if (isStatic) {
            callerTypeName = callerNode.get("name");
        } else {
            JmmType callerType = types.getExprType(callerNode);
            if (callerType instanceof JmmClassType classType) {
                callerTypeName = classType.fullyQualifiedName();
            } else {
                callerTypeName = callerType.print();
            }
        }

        List<String> expectedTypes = getExpectedParamTypes(callerTypeName, methodName, args.size());
        List<String> finalArgsCodes = new ArrayList<>();

        for (int i = 0; i < args.size(); i++) {
            JmmNode argNode = args.get(i);
            var argResult = visit(argNode);
            computation.append(argResult.getComputation());

            String argCode = argResult.getCode();

            if (expectedTypes != null && i < expectedTypes.size()) {
                String expectedOllirType = expectedTypes.get(i);
                String actualOllirType = ollirTypes.toOllirType(types.getExprType(argNode));

                if (!actualOllirType.equals(expectedOllirType)) {
                    String tmpArg = ollirTypes.nextTemp();
                    computation.append(tmpArg).append(expectedOllirType)
                            .append(" :=").append(expectedOllirType).append(SPACE)
                            .append(argCode)
                            .append(END_STMT);
                    finalArgsCodes.add(tmpArg + expectedOllirType);
                } else {
                    finalArgsCodes.add(argCode);
                }
            } else {
                finalArgsCodes.add(argCode);
            }
        }

        String argsCode = String.join(", ", finalArgsCodes);

        JmmType retType = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(retType);

        boolean isVoid = ollirType.equals(".V");
        String invokeKind = isStatic ? "invokestatic" : "invokevirtual";

        String callerCode;
        if (isStatic) {
            String fullCode = caller.getCode();
            callerCode = fullCode.contains(".") ? fullCode.substring(0, fullCode.lastIndexOf('.')) : fullCode;
        } else {
            callerCode = caller.getCode();
        }

        String temp = ollirTypes.nextTemp() + ollirType;

        if (!isVoid) {
            computation.append(temp)
                    .append(" :=")
                    .append(ollirType)
                    .append(SPACE);
        }

        computation.append(invokeKind)
                .append("(")
                .append(callerCode)
                .append(", \"")
                .append(methodName)
                .append("\"");

        if (!argsCode.isEmpty()) {
            computation.append(", ").append(argsCode);
        }

        computation.append(")")
                .append(ollirType)
                .append(END_STMT);

        return new OllirExprResult(isVoid ? "" : temp, computation);
    }


    private boolean isStatic(JmmNode node) {
        var callerNode = node.getChild(0);

        //if its not var, its not static
        if (!VAR_REF_EXPR.check(callerNode)) {
            return false;
        }

        String name = callerNode.get("name");

        //search in local var and param
        var methodAncestor = node.getAncestor(METHOD_DECL);
        if (methodAncestor.isPresent()) {
            var signature = types.getMethodDeclSignature(methodAncestor.get());
            var methodOpt = table.getMethod(signature);

            if (methodOpt.isPresent()) {
                var method = methodOpt.get();
                if (method.getLocalVariable(name).isPresent() || method.getParameter(name).isPresent()) {
                    return false;
                }
            }
        }

        //in the fields
        if (table.getField(name).isPresent()) {
            return false;
        }

        //check self class
        if (name.equals(table.getClassName())) {
            return true;
        }

        //chek external class
        var jmmTable = (JmmSymbolTable) table;
        return jmmTable.getImportNames().contains(name);
    }

    private OllirExprResult visitParenthesis(JmmNode node, Void unused) {
        return visit(node.getChild(0));
    }

    private OllirExprResult visitNegation(JmmNode node, Void unused) {
        var operand = visit(node.getChild(0));

        StringBuilder computation = new StringBuilder();
        computation.append(operand.getComputation());

        String tmp = ollirTypes.nextTemp() + ".bool";

        computation.append(tmp)
                .append(SPACE).append(ASSIGN).append(".bool").append(SPACE)
                .append("!.bool").append(SPACE)
                .append(operand.getCode())
                .append(END_STMT);

        return new OllirExprResult(tmp, computation);
    }

    private OllirExprResult visitUnaryPrefix(JmmNode node, Void unused) {
        String op = node.get("op");
        var operand = visit(node.getChild(0));

        if (op.equals("+")) {
            return operand;
        }

        StringBuilder computation = new StringBuilder();
        computation.append(operand.getComputation());

        JmmType resType = types.getExprType(node);
        String resOllirType = ollirTypes.toOllirType(resType);

        if (op.equals("++") || op.equals("--")) {
            String singleOp = op.equals("++") ? "+" : "-";

            JmmNode targetNode = node.getChild(0);

            if (ARRAY_ACCESS_EXPR.check(targetNode)) {
                var arrayRes = visit(targetNode.getChild(0));
                var indexRes = visit(targetNode.getChild(1));

                String tempRes = ollirTypes.nextTemp() + resOllirType;
                computation.append(tempRes).append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                        .append(operand.getCode()).append(SPACE)
                        .append(singleOp).append(resOllirType).append(" 1").append(resOllirType)
                        .append(END_STMT);

                computation.append(arrayRes.getCode())
                        .append("[").append(indexRes.getCode()).append("]")
                        .append(resOllirType)
                        .append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                        .append(tempRes)
                        .append(END_STMT);

                return new OllirExprResult(tempRes, computation);
            }

            while (!VAR_REF_EXPR.check(targetNode) && targetNode.getNumChildren() > 0) {
                targetNode = targetNode.getChild(0);
            }

            boolean isField = false;
            String id = null;

            if (VAR_REF_EXPR.check(targetNode)) {
                final String finalId = ollirTypes.sanitizeId(targetNode.get("name"));
                id = finalId;
                boolean isLocal = currentMethod.getLocalVariable(finalId).isPresent();
                boolean isParam = currentMethod.getParameter(finalId).isPresent();
                isField = table.getFields().stream().anyMatch(v -> v.name().equals(finalId)) && !isLocal && !isParam;
            }

            if (isField) {
                String tempRes = ollirTypes.nextTemp() + resOllirType;
                computation.append(tempRes).append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                        .append(operand.getCode()).append(SPACE)
                        .append(singleOp).append(resOllirType).append(" 1").append(resOllirType)
                        .append(END_STMT);

                computation.append("putfield(this, ").append(id).append(resOllirType).append(", ")
                        .append(tempRes).append(").V").append(END_STMT);

                return new OllirExprResult(tempRes, computation);
            }
            else {
                computation.append(operand.getCode())
                        .append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                        .append(operand.getCode()).append(SPACE)
                        .append(singleOp).append(resOllirType).append(" 1").append(resOllirType)
                        .append(END_STMT);
            }

            return new OllirExprResult(operand.getCode(), computation);
        }

        String tmp = ollirTypes.nextTemp() + resOllirType;

        if (op.equals("-")) {
            computation.append(tmp)
                    .append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                    .append("0").append(resOllirType).append(SPACE)
                    .append("-").append(resOllirType).append(SPACE)
                    .append(operand.getCode())
                    .append(END_STMT);
        }

        else {
            computation.append(tmp)
                    .append(SPACE).append(ASSIGN).append(resOllirType).append(SPACE)
                    .append(op).append(resOllirType).append(SPACE)
                    .append(operand.getCode())
                    .append(END_STMT);
        }

        return new OllirExprResult(tmp, computation);
    }

    private OllirExprResult visitImplicitCallExpr(JmmNode node, Void unused) {
        StringBuilder computation = new StringBuilder();

        String methodName = node.get("method");
        var args = node.getChildren();

        List<String> expectedTypes = getExpectedParamTypes(table.getClassName(), methodName, args.size());
        List<String> finalArgsCodes = new ArrayList<>();

        for(int i = 0; i < args.size(); i++) {
            JmmNode argNode = args.get(i);
            var argResult = visit(argNode);
            computation.append(argResult.getComputation());

            String argCode = argResult.getCode();

            if (expectedTypes != null && i < expectedTypes.size()) {
                String expectedOllirType = expectedTypes.get(i);
                String actualOllirType = ollirTypes.toOllirType(types.getExprType(argNode));

                if (!actualOllirType.equals(expectedOllirType)) {
                    String tmpArg = ollirTypes.nextTemp();
                    computation.append(tmpArg).append(expectedOllirType)
                            .append(" :=").append(expectedOllirType).append(" ")
                            .append(argCode)
                            .append(";\n");
                    finalArgsCodes.add(tmpArg + expectedOllirType);
                } else {
                    finalArgsCodes.add(argCode);
                }
            } else {
                finalArgsCodes.add(argCode);
            }
        }

        JmmType retType = types.getExprType(node);
        String ollirRetType = ollirTypes.toOllirType(retType);

        StringBuilder invoke = new StringBuilder();
        invoke.append("invokevirtual(this, \"").append(methodName).append("\"");

        for (String argCode : finalArgsCodes) {
            invoke.append(", ").append(argCode);
        }
        invoke.append(")").append(ollirRetType);

        // If void
        if (ollirRetType.equals(".V")) {
            return new OllirExprResult(invoke.toString(), computation.toString());
        }
        else {
            String tmp = ollirTypes.nextTemp();
            computation.append(tmp).append(ollirRetType)
                       .append(" :=").append(ollirRetType)
                       .append(" ").append(invoke).append(";\n");

            return new OllirExprResult(tmp + ollirRetType, computation.toString());
        }
    }

    private List<String> getExpectedParamTypes(String callerTypeName, String methodName, int numArgs) {
        String fullClassName = resolveFullClassName(callerTypeName);

        if (fullClassName.equals(table.getClassName())) {
            for (MethodSymbol method : table.getMethods(methodName)) {
                if (method.parameters().size() == numArgs) {
                    return method.parameters().stream()
                            .map(symbol -> ollirTypes.toOllirType(symbol.type()))
                            .collect(Collectors.toList());
                }
            }
        }

        try {
            Class<?> clazz = null;
            try {
                clazz = Class.forName(fullClassName, false, Thread.currentThread().getContextClassLoader());
            } catch (ClassNotFoundException e) {
                clazz = Class.forName(fullClassName, false, this.getClass().getClassLoader());
            }

            if (clazz != null) {
                for (java.lang.reflect.Method m : clazz.getMethods()) {
                    if (m.getName().equals(methodName) && m.getParameterCount() == numArgs) {
                        List<String> typesList = new java.util.ArrayList<>();
                        for (Class<?> pType : m.getParameterTypes()) {
                            typesList.add(toOllirTypeFromClass(pType));
                        }
                        return typesList;
                    }
                }
            }
        } catch (Throwable t) {
            // Fall through to heuristic if reflection fails completely
        }

        return null;
    }

    private String resolveFullClassName(String className) {
        if (className.equals(table.getClassName())) {
            return table.getClassName();
        }
        for (String imp : table.getImports()) {
            if (imp.equals(className) || imp.endsWith("." + className)) {
                return imp;
            }
        }
        return className;
    }

    private String toOllirTypeFromClass(Class<?> pType) {
        if (pType == int.class) return ".i32";
        if (pType == boolean.class) return ".bool";
        if (pType == void.class) return ".V";
        if (pType == int[].class) return ".array.i32";
        if (pType == String[].class) return ".array.String";
        return "." + pType.getSimpleName();
    }

}

