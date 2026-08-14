package pt.up.fe.comp2026.ast;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Signature;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;


/**
 * Utility methods regarding types.
 */
public class TypeUtils {


    private final JmmSymbolTable table;

    public TypeUtils(SymbolTable table) {
        this.table = (JmmSymbolTable) table;
    }

    public static TypeUtils with(SymbolTable table) {
        return new TypeUtils(table);
    }

    public static JmmPrimitiveType intType() {
        return JmmPrimitiveType.INT;
    }

    public boolean isAssignable(JmmType from, JmmType to) {
        if (from.equals(to) || from.print().equals(to.print())) {
            return true;
        }

        //if an array is assignable to other
        if (from instanceof JmmArrayType(var fromItem, var fromDim) && to instanceof JmmArrayType(var toItem, var toDim)) {

            if (fromDim == toDim) {
                return isAssignable(fromItem, toItem);
            }
            return false;
        }

        if (from instanceof JmmClassType fromClass && to instanceof JmmClassType toClass) {

            //any class is assignable to bject
            if (toClass.fullyQualifiedName().equals("java.lang.Object") || toClass.fullyQualifiedName().equals("Object")) {
                return true;
            }

            String current = fromClass.fullyQualifiedName();
            String target = toClass.fullyQualifiedName();

            while (current != null) {

                if (matchesClassName(current, target)) {
                    return true;
                }

                String next = table.getSuperClass(current);
                if (next == null) break;
                current = next;
            }

            //helpers to check origin and destiny
            var fromClassOpt = tryGetJavaClass(fromClass.fullyQualifiedName());
            var toClassOpt = tryGetJavaClass(toClass.fullyQualifiedName());

            // Check if they both exist before Java evaluates if it is possible
            if (fromClassOpt.isPresent() && toClassOpt.isPresent()) {
                return toClassOpt.get().isAssignableFrom(fromClassOpt.get());
            }
        }
        return false;
    }

    private Optional<Class<?>> tryGetJavaClass(String className) {
        //try to get the class
        var classOpt = table.getImporter().tryClassOf(className);

        // if we dont find, we will assume thats java.lang
        if (classOpt.isEmpty()) {
            classOpt = table.getImporter().tryClassOf("java.lang." + className);
        }

        return classOpt;
    }

    private boolean matchesClassName(String a, String b) {
        if (a.equals(b)) return true;

        // compare simple names
        String simpleA = a.contains(".") ? a.substring(a.lastIndexOf('.') + 1) : a;
        String simpleB = b.contains(".") ? b.substring(b.lastIndexOf('.') + 1) : b;

        return simpleA.equals(simpleB);
    }

    public JmmType getVarExprTypeFromName(String name, JmmNode context) {

        var methodNodeOpt = context.getAncestor(METHOD_DECL);
        
        if (methodNodeOpt.isPresent()) {
            var methodNode = methodNodeOpt.get();
            var signature = getMethodDeclSignature(methodNode);
            var method = table.getMethod(signature).orElseThrow();

            var local = method.getLocalVariable(name);
            if (local.isPresent())
                return local.get().type();

            var param = method.getParameter(name);
            if (param.isPresent())
                return param.get().type();
        }

        var field = table.getField(name);
        if (field.isPresent())
            return field.get().type();

        // name is the own class name
        if (name.equals(table.getClassName())) {
            return new JmmClassType(table.getFullyQualifiedName(), false, false);
        }

        //name is an imported class
        if (table.getImportNames().contains(name)) {
            var fullImport = table.getImports().stream().filter(i -> i.endsWith(name)).findFirst().orElseThrow();
            return new JmmClassType(fullImport, true, false);
        }

        throw new RuntimeException("Undeclared variable '" + name + "'");
    }

    public static JmmType convertType(JmmNode typeNode, String currentClass, List<String> imports, Importer importer) {
        assert (TYPE.check(typeNode));

        String name = typeNode.get("name");

        JmmType baseType;

        var primitiveOpt = JmmPrimitiveType.fromString(name);

        if (primitiveOpt.isPresent()) {
            baseType = primitiveOpt.get();
        }
        else {
            // class type

            String FQName = name;
            boolean isImported = false;

            if(currentClass.equals(name) || currentClass.endsWith("." + name)) {
                FQName = currentClass;
            }

            for(String imp : imports) {
                if (imp.endsWith("." + name) || imp.equals(name)) {
                    FQName = imp;
                    isImported = true;
                    break;
                }
            }

            if(!isImported && importer.isImplicitImport(name)) {
                isImported = true;
            }

            baseType = new JmmClassType(FQName, isImported, false);
        }

        //count the number of dims
        int dims = 0;
        if (typeNode.getAttributes().contains("arrayDims")) {
            dims = typeNode.getObjectAsList("arrayDims", Object.class).size();
        }

        //if dim>0, we create a JmmArrayType with N dimensions
        return dims > 0 ? new JmmArrayType(baseType, dims) : baseType;
    }

    public JmmType convertType(JmmNode typeNode) {
        return convertType(typeNode, table.getFullyQualifiedName(), table.getImports(), table.getImporter());
    }


    /**
     * Gets the {@link JmmType} of an arbitrary expression.
     *
     * @param expr
     * @return
     */
    public JmmType getExprType(JmmNode expr) {
        return switch (expr.getKind()) {
            case INTEGER_LITERAL -> intType();

            case BOOLEAN_LITERAL -> JmmPrimitiveType.BOOLEAN;

            case VAR_REF_EXPR -> getVarExprType(expr);

            case BINARY_EXPR -> getBinExprType(expr);

            case PARENTHESIS_EXPR -> getExprType(expr.getChild(0));

            case NEGATION_EXPR -> {
                var inner = getExprType(expr.getChild(0));
                if(!inner.equals(JmmPrimitiveType.BOOLEAN)) {
                    throw new RuntimeException("Negation requires boolean");
                }
                yield JmmPrimitiveType.BOOLEAN;
            }

            case UNARY_PREFIX_EXPR -> {
                var inner = getExprType(expr.getChild(0));

                if(!inner.equals(intType())) {
                    throw new RuntimeException("Unary operator requires integer");
                }

                yield intType();
            }

            case ARRAY_ACCESS_EXPR -> {
                var arrayType = getExprType(expr.getChild(0));
                var indexType = getExprType(expr.getChild(1));

                if(!indexType.equals(intType())) {
                    throw new RuntimeException("Array index must be int");
                }

                if (arrayType instanceof JmmArrayType arr) {
                    int dims = arr.dimension();

                    if (dims > 1) {
                        yield new JmmArrayType(arr.itemType(), dims - 1); //we enter the array, there are fewer dims
                    }

                    else {
                        yield arr.itemType();
                    }
                }

                throw new RuntimeException("Trying to index non-array");
            }

            case LENGTH_EXPR -> intType();

            case NEW_ARRAY_EXPR -> {

                //if we declare an array without at least one size, we have an error
                if (expr.getNumChildren() == 0) {
                    throw new RuntimeException("Array must have at least one specified dimension size");
                }

                //used so we can suport N dimension arrays
                for (var child : expr.getChildren()) {
                    var sizeType = getExprType(child);
                    if(!sizeType.equals(intType())) {
                        throw new RuntimeException("Array size must be int");
                    }
                }

                int emptyBrackets = 0;
                if (expr.getAttributes().contains("empty")) {
                    emptyBrackets = expr.getObjectAsList("empty", Object.class).size();
                }

                int totalDims = expr.getNumChildren() + emptyBrackets;

                yield new JmmArrayType(intType(), totalDims);
            }

            case ARRAY_INIT_EXPR -> {
                for (var child : expr.getChildren()) {
                    var elemType = getExprType(child);

                    if(!elemType.equals(intType())) {
                        throw new RuntimeException("Array initializer must contain integers");
                    }
                }
                yield new JmmArrayType(intType(), 1);
            }

            case NEW_OBJECT_EXPR -> {
                String className = expr.getAttributes().contains("className") ? expr.get("className") : expr.get("name");

                // Evaluate arguments
                List<JmmType> argTypes = new ArrayList<>();
                for (var child : expr.getChildren()) {
                    argTypes.add(getExprType(child));
                }

                // Check if it is the current class (Default constructor only)
                if (matchesClassName(className, table.getClassName())) {
                    if (!argTypes.isEmpty()) {
                        throw new RuntimeException("Cannot instantiate current class with arguments (only default constructor is supported).");
                    }
                    yield new JmmClassType(table.getFullyQualifiedName(), false, false);
                }

                // Resolve Fully Qualified Name (FQN) for imported classes
                String fqn_class = className;
                boolean isImported = false;
                for (String import_ : table.getImports()) {
                    if (import_.endsWith("." + className) || import_.equals(className)) {
                        fqn_class = import_;
                        isImported = true;
                        break;
                    }
                }

                var classOpt = tryGetJavaClass(fqn_class);
                if (classOpt.isPresent()) {
                    Class<?> clazz = classOpt.get();
                    boolean constructorFound = false;

                    outer:
                    for (var constructor : clazz.getConstructors()) {
                        if (constructor.getParameterCount() != argTypes.size()) continue;

                        var paramTypes = constructor.getParameterTypes();
                        for (int i = 0; i < paramTypes.length; i++) {
                            if (!isCompatible(argTypes.get(i), paramTypes[i])) {
                                continue outer;
                            }
                        }

                        constructorFound = true;
                        break;
                    }

                    if (!constructorFound) {
                        throw new RuntimeException("No matching constructor found for imported class '" + className + "' with the provided arguments.");
                    }

                    yield new JmmClassType(fqn_class, true, false);
                }

                if (isImported || table.getImporter().isImplicitImport(className)) {
                    yield new JmmClassType(fqn_class, true, false);
                }

                throw new RuntimeException("Cannot instantiate unknown class '" + className + "'");
            }

            case THIS_EXPR -> new JmmClassType(table.getFullyQualifiedName(), false, false);

            case IMPLICIT_CALL_EXPR, METHOD_CALL_EXPR -> {
                var methodName = expr.get("method");

                // Get argument types
                List<JmmType> argTypes = new ArrayList<>();

                for (var child: expr.getChildren()) {

                    // Skip the caller object
                    if (expr.getKind().equals(METHOD_CALL_EXPR) && child == expr.getChild(0))
                        continue;

                    argTypes.add(getExprType(child));
                }

                // Determine target class
                JmmType targetType;

                if (expr.getKind().equals(IMPLICIT_CALL_EXPR)) {
                    // foo()
                    targetType = new JmmClassType(table.getFullyQualifiedName(), false, false);
                }
                else {
                    // obj.foo()
                    var caller = expr.getChild(0);
                    targetType = getExprType(caller);
                }

                // Current class
                if (targetType instanceof JmmClassType classType) {
                    String className = classType.fullyQualifiedName();

                    if (className.equals(table.getFullyQualifiedName())) {

                        //goes throught all the mothods with the same name to check isAssignable
                        Optional<MethodSymbol> resolvedMethod = Optional.empty();

                        for (var candidateMathod : table.getMethods(methodName)) {
                            var params = candidateMathod.parameters();

                            if (params.size() != argTypes.size()) continue;

                            //check if each argument is assignable to the corresponding parameter type
                            boolean allMatch = true;
                            for (int i = 0; i < params.size(); i++) {
                                if (!isAssignable(argTypes.get(i), params.get(i).type())) {

                                    //if one argument is incompatible the candidate dont match
                                    allMatch = false;
                                    break;
                                }
                            }

                            if (allMatch) {
                                resolvedMethod = Optional.of(candidateMathod);
                                break;
                            }
                        }

                        if (resolvedMethod.isPresent()) {
                            var methodSymbol = resolvedMethod.get();

                            //if it is in the form className.method(), it must be static
                            if (expr.getKind().equals(METHOD_CALL_EXPR)) {
                                var caller = expr.getChild(0);

                                if (caller.getKind().equals(VAR_REF_EXPR) && caller.get("name").equals(table.getClassName())) {
                                    if (!methodSymbol.isStatic()) {
                                        throw new RuntimeException("Cannot invoke non-static method '" + methodName + "'");
                                    }
                                }
                            }
                            yield methodSymbol.returnType();
                        }

                        //check if exists in the superclasse
                        if (table.getSuper() != null && !table.getSuper().isEmpty()) {
                            String superName = table.getSuper();

                            var fqnSuperOpt = table.getImportedFullyQualifiedName(superName);
                            String fqSuper = fqnSuperOpt.orElse(superName);

                            classType = new JmmClassType(fqSuper, true, false);
                            className = classType.fullyQualifiedName();
                        }

                        else {
                            throw new RuntimeException("Method '" + methodName + "' not found in class '" + className + "'");
                        }
                    }

                    //check if it is from an imported/external class
                    boolean isExternal = table.getImportNames().contains(classType.name())
                            || table.isImplicitImport(classType.name())
                            || (table.getSuper() != null && className.endsWith(table.getSuper()));

                    if (isExternal) {
                        var classOpt = tryGetJavaClass(className);

                        if (classOpt.isEmpty()) {
                            yield new JmmClassType("Object", true, false);
                        }

                        Class<?> clazz = classOpt.get();

                        outer:
                        for (var method : clazz.getMethods()) {

                            if (method.isBridge() || method.isSynthetic()) continue;

                            if (!method.getName().equals(methodName)) continue;

                            if (method.getParameterCount() != argTypes.size()) continue;

                            var paramTypes = method.getParameterTypes();

                            for (int i = 0; i < paramTypes.length; i++) {
                                if (!isCompatible(argTypes.get(i), paramTypes[i])) {
                                    continue outer;
                                }
                            }

                            //block if we call a non static method in imported class
                            if (expr.getKind().equals(METHOD_CALL_EXPR)) {
                                var caller = expr.getChild(0);

                                if (caller.getKind().equals(VAR_REF_EXPR) && table.getImportNames().contains(caller.get("name"))) {
                                    if (!java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                                        throw new RuntimeException("Cannot invoke non-static method '" + methodName + "'");
                                    }
                                }
                            }

                            yield fromJavaType(method.getReturnType());
                        }

                        throw new RuntimeException("No matching method '" + methodName + "' for imported class '" + className + "'");
                    }

                    throw new RuntimeException("Unknown class '" + className + "'");
                }

                throw new RuntimeException("Cannot call method on non-object type");
            }

            default ->
                    throw new UnsupportedOperationException("Can't compute type for expression kind '" + expr.getKind() + "'");
        };
    }


    public Signature getMethodDeclSignature(JmmNode methodDecl) {
        // Ensure given node is a MethodDecl
        METHOD_DECL.check(methodDecl);

        // Get name of the method
        var methodName = methodDecl.get("name");

        List<JmmType> params = new ArrayList<>();

        for (var param : methodDecl.getChildren(PARAM)) {
            var typeNode = param.getChild(0);
            params.add(convertType(typeNode));
        }

        // Create method signature with method name and types of parameters
        return new Signature(methodName, params);
    }


    private JmmType getBinExprType(JmmNode binaryExpr) {

        // Get operator
        String operator = binaryExpr.get("op");

        var leftType = getExprType(binaryExpr.getChild(0));
        var rightType = getExprType(binaryExpr.getChild(1));

        switch(operator) {

            // Arithmetic
            case "+", "-", "*", "/", "%" -> {
                if (!leftType.equals(intType()) || !rightType.equals(intType())) {
                    throw new RuntimeException("Arithmetic operator '" + operator + "' requires integer operands");
                }
                return intType();
            }

            // Comparison
            case ">", "<", "<=", ">=" -> {
                if(!leftType.equals(intType()) || !rightType.equals(intType())) {
                    throw new RuntimeException("Comparison operator '" + operator + "' requires integer operands");
                }
                return JmmPrimitiveType.BOOLEAN;
            }

            // Logical
            case "&&", "||" -> {
                if(!leftType.equals(JmmPrimitiveType.BOOLEAN) || !rightType.equals(JmmPrimitiveType.BOOLEAN)) {
                    throw new RuntimeException("Logical operator '" + operator + "' requires boolean operands");
                }
                return JmmPrimitiveType.BOOLEAN;
            }

            // Equality
            case "==", "!=" -> {
                if(!isAssignable(leftType, rightType) && !isAssignable(rightType, leftType)) {
                    throw new RuntimeException("Cannot compare types '" + leftType.print() + "' and '" + rightType.print() + "'");
                }
                return JmmPrimitiveType.BOOLEAN;
            }
            default -> throw new RuntimeException("Unknown operator '" + operator + "' of expression '" + binaryExpr + "'");
        }
    }

    private JmmType getVarExprType(JmmNode varRefExpr) {
        var name = varRefExpr.get("name");

        var methodNodeOpt = varRefExpr.getAncestor(METHOD_DECL);
        
        if (methodNodeOpt.isPresent()) {
            var methodNode = methodNodeOpt.get();
            var signature = getMethodDeclSignature(methodNode);
            var method = table.getMethod(signature).orElseThrow();

            // local variables
            var local = method.getLocalVariable(name);
            if (local.isPresent())
                return local.get().type();

            // parameters
            var param = method.getParameter(name);
            if (param.isPresent())
                return param.get().type();
        }

        // fields
        var field = table.getField(name);
        if (field.isPresent())
            return field.get().type();

        // if the name is the class name, the type is the class itself
        if (name.equals(table.getClassName())) {
            return new JmmClassType(table.getFullyQualifiedName(), false, false);
        }

        // check if the name is from an imported class
        if (table.getImportNames().contains(name)) {
            var fqn_var = table.getImportedFullyQualifiedName(name).orElse(name);
            return new JmmClassType(fqn_var, true, false);
        }

        throw new RuntimeException("Variable '" + name + "' does not exist.");
    }

    private JmmType fromJavaType(Class<?> type) {

        if (type == int.class) return JmmPrimitiveType.INT;
        if (type == boolean.class) return JmmPrimitiveType.BOOLEAN;
        if (type == void.class) return JmmPrimitiveType.VOID;

        if (type.isArray()) {
            return new JmmArrayType(fromJavaType(type.getComponentType()), 1);
        }

        // objects
        return new JmmClassType(type.getName(), true, false);
    }

    private boolean isCompatible(JmmType jmmType, Class<?> javaType) {
        JmmType expected = fromJavaType(javaType);
        return isAssignable(jmmType, expected);
    }

}
