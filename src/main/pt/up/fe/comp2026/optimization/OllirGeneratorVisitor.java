package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.utils.Attributes;
import pt.up.fe.comp2026.ast.AccessType;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;
import pt.up.fe.specs.util.utilities.StringLines;
import pt.up.fe.comp2026.optimization.OllirExprResult;

import java.util.stream.Collectors;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Generates OLLIR code from JmmNodes that are not expressions.
 */
public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";
    private final String NL = "\n";
    private final String L_BRACKET = " {\n";
    private final String R_BRACKET = "}\n";


    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    private final OllirExprGeneratorVisitor exprVisitor;

    private MethodSymbol currentMethod;

    private int labelCounter = 0;

    public OllirGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        exprVisitor = new OllirExprGeneratorVisitor(table, ollirTypes);
        currentMethod = null;
    }


    @Override
    protected void buildVisitor() {

        addVisit(PROGRAM, this::visitProgram);
        addVisit(PACKAGE_DECL, this::visitPackageDecl);
        addVisit(CLASS_DECL, this::visitClass);
        addVisit(VAR_DECL, this::simpleVarDecl);
        addVisit(PARAM, this::visitParam);
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(RETURN_STMT, this::visitReturn);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
        addVisit(IMPORT_DECL, this::visitImportDecl);
        addVisit(BLOCK_STMT, this::visitBlockStmt);
        addVisit(IF_STMT, this::visitIfStmt);
        addVisit(WHILE_STMT, this::visitWhileStmt);
        addVisit(EXPR_STMT, this::visitExprStmt);
        setDefaultVisit(this::defaultVisit);
    }

    private String nextLabel() {
        return "L" + (labelCounter++);
    }


    private String simpleVarDecl(JmmNode varDecl, Void unused) {

        String name = ollirTypes.sanitizeId(varDecl.get("name"));

        JmmNode typeNode = varDecl.getChildren(TYPE).get(0);

        String ollirType = ollirTypes.toOllirType(typeNode);

        return ".field " + name + ollirType + END_STMT;
    }

    private String visitParam(JmmNode node, Void unused) {
        String name = ollirTypes.sanitizeId(node.get("name"));

        JmmNode typeNode = node.getChildren(TYPE).get(0);

        String type = ollirTypes.toOllirType(typeNode);

        return name + type;
    }


    private String visitPackageDecl(JmmNode packageDecl, Void unused) {
        return "package " + String.join(".", packageDecl.getObjectAsList("path", String.class)) + END_STMT;
    }


    private String visitAssignStmt(JmmNode node, Void unused) {
        var rhs = exprVisitor.visit(node.getChild(0));

        // code to compute self
        // statement has type of lhs
        var varName = node.get(JmmAttributes.ASSIGN_STMT.VAR);

        boolean isLocal = currentMethod.localVariables().stream()
                .anyMatch(v -> v.name().equals(varName));
        boolean isParam = currentMethod.parameters().stream()
                .anyMatch(p -> p.name().equals(varName));

        boolean isField = !isLocal && !isParam && table.getFields().stream()
                .anyMatch(f -> f.name().equals(varName));

        JmmType varType = types.getVarExprTypeFromName(varName, node);
        String typeString = ollirTypes.toOllirType(varType);
        var varCode = ollirTypes.sanitizeId(varName) + typeString;


        var code = new StringBuilder();

        // code to compute the children
        code.append(rhs.getComputation());

        if (isField) {
            // putfield instruction
            code.append("putfield(this, ")
                    .append(varCode)
                    .append(", ")
                    .append(rhs.getCode())
                    .append(").V")
                    .append(END_STMT);
        } else {
            // local variable assignment
            code.append(varCode);
            code.append(SPACE);

            code.append(ASSIGN);
            code.append(typeString);
            code.append(SPACE);

            code.append(rhs.getCode());

            code.append(END_STMT);
        }

        return code.toString();
    }

    private String visitReturn(JmmNode node, Void unused) {

        StringBuilder code = new StringBuilder();

        JmmType retType = currentMethod.returnType();
        String ollirType = ollirTypes.toOllirType(retType);

        if (node.getNumChildren() == 0) {
            code.append("ret")
                .append(ollirType)
                .append(END_STMT);
            return code.toString();
        }

        var expr = exprVisitor.visit(node.getChild(0));


        code.append(expr.getComputation());

        code.append("ret")
            .append(ollirType)
            .append(SPACE)
            .append(expr.getCode())
            .append(END_STMT);

        return code.toString();
    }

    private String visitMethodDecl(JmmNode node, Void unused) {

        currentMethod = table.getMethod(TypeUtils.with(table).getMethodDeclSignature(node)).orElseThrow();
        exprVisitor.setCurrentMethod(currentMethod);

        StringBuilder code = new StringBuilder(".method ");

        node.getOptional("visibility").ifPresent(vis -> code.append(vis).append(" "));

        boolean isStatic = node.getOptional("isStatic").isPresent();

        if (isStatic) {
            code.append("static ");
        }

        // name
        var name = ollirTypes.sanitizeId(node.get("name"));
        code.append(name);

        // params
        var paramsCode = node.getChildren(PARAM)
                .stream()
                .map(this::visit)
                .collect(Collectors.joining(", "));
        code.append("(" + paramsCode + ")");

        // type
        var retType = ollirTypes.toOllirType(currentMethod.returnType());//table.getReturnType(node.get("name")));
        code.append(retType);
        code.append(L_BRACKET);

        var stmts = node.getChildren(STMT);
        if (!stmts.isEmpty()) {
            // rest of its children stmts
            var stmtsCode = stmts.stream().map(this::visit).collect(Collectors.joining("\n   ", "   ", ""));
            code.append(stmtsCode);
        }

        if (currentMethod.returnType().equals(JmmPrimitiveType.VOID)) {
            code.append("   ret.V;\n");
        }

        code.append(R_BRACKET);
        code.append(NL);

        currentMethod = null;

        return code.toString();
    }

    private String visitClass(JmmNode node, Void unused) {

        StringBuilder code = new StringBuilder();

        code.append(NL);
        code.append(table.getClassName());

        String superClass = table.getSuper();

        if (superClass != null && !superClass.equals("Object")) {
            code.append(" extends ");
            code.append(superClass);
        }

        code.append(L_BRACKET);
        code.append(NL);
        code.append(NL);

        for (var field : table.getFields()) {
            String name = ollirTypes.sanitizeId(field.name());
            String type = ollirTypes.toOllirType(field.type());

            code.append(".field ")
                .append(name)
                .append(type)
                .append(END_STMT);
        }

        code.append(buildConstructor(node));
        code.append(NL);

        for (var child : node.getChildren(METHOD_DECL)) {
            var result = visit(child);
            code.append(result);
        }

        code.append(R_BRACKET);

        return code.toString();
    }

    private String buildConstructor(JmmNode classNode) {

        StringBuilder code = new StringBuilder();

        code.append(".construct().V {\n");

        String superClass = table.getSuper();

        if(superClass == null || superClass.isEmpty()) {
            superClass = "Object";
        }

        code.append("    invokespecial(this.")
            .append(superClass)
            .append(", \"<init>\").V;\n");

        for (var field : classNode.getChildren(VAR_DECL)) {

            if (field.getNumChildren() > 1) {

                String name = ollirTypes.sanitizeId(field.get("name"));
                String type = ollirTypes.toOllirType(field.getChild(0));

                var expr = exprVisitor.visit(field.getChild(1));

                code.append(expr.getComputation());

                code.append("    putfield(this, ")
                    .append(name)
                    .append(type)
                    .append(", ")
                    .append(expr.getCode())
                    .append(").V;\n");
            }
        }

        code.append("    ret.V;\n");

        code.append("}\n");

        return code.toString();
    }

    private String visitProgram(JmmNode node, Void unused) {

        StringBuilder code = new StringBuilder();

        node.getChildren().stream().map(this::visit).forEach(code::append);

        return code.toString();
    }

    private String visitImportDecl(JmmNode node, Void unused) {
        var path = node.getObjectAsList("path", String.class);
        return "import " + String.join(".", path) + ";\n";
    }

    private String visitBlockStmt(JmmNode node, Void unused) {
        return node.getChildren().stream()
                .map(this::visit)
                .collect(Collectors.joining());
    }

    private String visitIfStmt(JmmNode node, Void unused) {

        var condition = exprVisitor.visit(node.getChild(0));
        var thenStmt = node.getChild(1);
        var elseStmt = node.getNumChildren() > 2 ? node.getChild(2) : null;

        String labelThen = nextLabel();
        String labelEnd = nextLabel();

        StringBuilder code = new StringBuilder();

        code.append(condition.getComputation());

        if (elseStmt == null) {
            code.append("if (")
                    .append(condition.getCode())
                    .append(") goto ")
                    .append(labelThen)
                    .append(END_STMT);

            code.append("goto ").append(labelEnd).append(END_STMT);

            code.append(labelThen).append(":\n");
            code.append(visit(thenStmt));

            code.append(labelEnd).append(":\n");
        } else {
            String labelElse = nextLabel();

            code.append("if (")
                    .append(condition.getCode())
                    .append(") goto ")
                    .append(labelThen)
                    .append(END_STMT);

            code.append("goto ").append(labelElse).append(END_STMT);

            code.append(labelThen).append(":\n");
            code.append(visit(thenStmt));
            code.append("goto ").append(labelEnd).append(END_STMT);

            code.append(labelElse).append(":\n");
            code.append(visit(elseStmt));

            code.append(labelEnd).append(":\n");
        }

        return code.toString();
    }

    private String visitWhileStmt(JmmNode node, Void unused) {

        var conditionNode = node.getChild(0);
        var bodyNode = node.getChild(1);

        String labelCond = nextLabel();
        String labelBody = nextLabel();
        String labelEnd = nextLabel();

        StringBuilder code = new StringBuilder();

        code.append(labelCond).append(":\n");

        var condition = exprVisitor.visit(conditionNode);

        code.append(condition.getComputation());

        code.append("if (")
            .append(condition.getCode())
            .append(") goto ")
            .append(labelBody)
            .append(END_STMT);

        code.append("goto ").append(labelEnd).append(END_STMT);

        code.append(labelBody).append(":\n");
        code.append(visit(bodyNode));

        code.append("goto ").append(labelCond).append(END_STMT);

        code.append(labelEnd).append(":\n");

        return code.toString();
    }

    private String visitArrayAssignStmt(JmmNode node, Void unused) {
        String rawVarName = node.get("var");
        var varName = ollirTypes.sanitizeId(rawVarName);
        JmmType arrayType = types.getVarExprTypeFromName(rawVarName, node);

        int numChildren = node.getNumChildren();
        var value = exprVisitor.visit(node.getChild(numChildren - 1));

        StringBuilder code = new StringBuilder();

        // Check if the array is a field
        boolean isLocal = currentMethod.localVariables().stream()
                .anyMatch(v -> v.name().equals(rawVarName));
        boolean isParam = currentMethod.parameters().stream()
                .anyMatch(p -> p.name().equals(rawVarName));
        boolean isField = !isLocal && !isParam && table.getFields().stream()
                .anyMatch(f -> f.name().equals(rawVarName));

        String currentRef = varName;
        JmmType currentType = arrayType;

        // If it's a field, we must getfield it first into a temp variable
        if (isField) {
            String curOllirType = ollirTypes.toOllirType(currentType);
            String tmp = ollirTypes.nextTemp();
            code.append(tmp).append(curOllirType)
                    .append(" :=").append(curOllirType)
                    .append(" getfield(this, ").append(varName).append(curOllirType).append(")")
                    .append(curOllirType).append(";\n");
            currentRef = tmp;
        }

        // Process intermediate indices (for multidimensional arrays)
        for(int i = 0; i < numChildren - 2; i++) {
            var index = exprVisitor.visit(node.getChild(i));
            code.append(index.getComputation());

            JmmArrayType curArrType = (JmmArrayType) currentType;
            JmmArrayType nextType = JmmArrayType.of(curArrType.itemType(), curArrType.dimension() - 1);

            String curOllirType = ollirTypes.toOllirType(currentType);
            String nextOllirType = ollirTypes.toOllirType(nextType);

            String tmp = ollirTypes.nextTemp();

            code.append(tmp).append(nextOllirType)
                    .append(" :=").append(nextOllirType).append(" ")
                    .append(currentRef).append(curOllirType)
                    .append("[").append(index.getCode()).append("]").append(nextOllirType)
                    .append(";\n");

            currentRef = tmp;
            currentType = nextType;
        }

        var lastIndex = exprVisitor.visit(node.getChild(numChildren-2));
        code.append(lastIndex.getComputation());
        code.append(value.getComputation());

        JmmArrayType curArrType = (JmmArrayType) currentType;
        JmmType assignType = (curArrType.dimension() > 1)
                ? JmmArrayType.of(curArrType.itemType(), curArrType.dimension() - 1)
                : curArrType.itemType();

        String assignOllirType = ollirTypes.toOllirType(assignType);

        // If currentRef is a field, use the plain varName (without type) for the target
        String targetBase = isField && currentRef.equals(varName) ? varName : currentRef;

        code.append(targetBase)
                .append(isField && targetBase.equals(varName) ? ollirTypes.toOllirType(arrayType) : "") // rarely hit if multidimensional logic correctly changes currentRef
                .append("[").append(lastIndex.getCode()).append("]")
                .append(assignOllirType)
                .append(" :=").append(assignOllirType)
                .append(SPACE).append(value.getCode())
                .append(END_STMT);

        return code.toString();
    }

    private String visitExprStmt(JmmNode node, Void unused) {
        var expr = exprVisitor.visit(node.getChild(0));
        return expr.getComputation();
    }

    /**
     * Default visitor. Visits every child node and return an empty string.
     *
     * @param node
     * @param unused
     * @return
     */
    private String defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return "";
    }
}
