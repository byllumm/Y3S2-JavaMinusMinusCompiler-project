package pt.up.fe.comp2026.symboltable;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Visibility;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp.jmm.utils.Attributes;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.*;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class JmmSymbolTableBuilder {

    private final JmmNode root;
    private final Importer importer;
    public String className;
    private final List<Report> reports;
    private final List<String> imports;
    private final Map<String, String> declaredClasses;

    /**
     * Only build() can create new instances, this ensures that each instance is used only once,
     * and we do not have to worry about "cleaning state".
     */
    private JmmSymbolTableBuilder(JmmNode root) {
        this.root = root;
        reports = new ArrayList<>();
        imports = new ArrayList<>();
        declaredClasses = new HashMap<>();
        this.importer = Importer.fromThisClassPath();
    }

    private JmmType buildType(JmmNode typeNode) {
        String typeName = typeNode.get("name");


        //count the dim blocks that we get in the grammar
        int dims = 0;
        if (typeNode.getAttributes().contains("arrayDims")) {
            dims = typeNode.getObjectAsList("arrayDims", Object.class).size();
        }

        var primitiveOpt = JmmPrimitiveType.fromString(typeName);

        if (primitiveOpt.isPresent()) {
            JmmType baseType = primitiveOpt.get();
            return dims > 0 ? new JmmArrayType(baseType, dims) : baseType;
        }

        String fqName = typeName;
        boolean isImported = false;

        //see if it's class we are currently declaring
        if (declaredClasses.containsKey(typeName)) {
            fqName = declaredClasses.get(typeName);
        } else {
            // see if it's an explicit import
            for (String imp : this.imports) {
                if (imp.endsWith("." + typeName) || imp.equals(typeName)) {
                    fqName = imp; //fully qualified name
                    isImported = true;
                    break;
                }
            }
        }

        // see if it's an implicit import
        if (!isImported && !declaredClasses.containsKey(typeName) && importer.isImplicitImport(typeName)) {
            isImported = true;
        }

        JmmType baseType = new JmmClassType(fqName, isImported, false);

        return dims > 0 ? new JmmArrayType(baseType, dims) : baseType;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();
        Set<String> fieldNames = new HashSet<>();

        for (JmmNode varDecl : classDecl.getChildren(VAR_DECL)) {
            JmmType type = buildType(varDecl.getChildren(TYPE).get(0));
            String name = varDecl.get("name");

            //checks for duplicate field declarations
            if (fieldNames.contains(name)) {
                reports.add(newError(varDecl, "Field '" + name + "' is already declared."));
            } else {
                fieldNames.add(name);
                fields.add(new Symbol(type, name));
            }
        }
        return fields;
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(
                Stage.SEMANTIC,
                NodeUtils.getLine(node),
                NodeUtils.getColumn(node),
                message,
                null);
    }

    public static SymbolTableBuilderResult build(JmmNode root) {
        return new JmmSymbolTableBuilder(root).buildInternal();
    }
    private SymbolTableBuilderResult buildInternal() {
        //Extract Package
        var packageNodes = root.getChildren(PACKAGE_DECL);
        String packagePath = "";
        if (!packageNodes.isEmpty()) {
            var packageDecl = packageNodes.get(0);
            packagePath = String.join(".", packageDecl.getObjectAsList("path", String.class));
        }

        //Extract class name and superclass
        var classDecl = root.getChildren(CLASS_DECL).get(0);
        this.className = classDecl.get("name");
        var fullyQualifiedName = packagePath.isEmpty() ? className : packagePath + "." + className;

        if (declaredClasses.containsKey(className)) {
            reports.add(newError(root, "'" + className + "' is already defined in this compilation unit"));
        }
        declaredClasses.put(className, fullyQualifiedName);

        //extract imports and validate existence
        for (JmmNode importNode : root.getChildren(IMPORT_DECL)) {
            var importPathList = importNode.getObjectAsList("path", String.class);
            String importString = String.join(".", importPathList);

            if (!this.imports.contains(importString)) {
                this.imports.add(importString);

                // check if the class exists
                boolean existsInPath = importer.inClassPath(importString);
                boolean existsAsJavaClass = importer.tryClassOf(importString).isPresent();

                if (!existsInPath && !existsAsJavaClass) {
                    reports.add(newError(importNode, "Imported class '" + importString + "' doesn't exist."));
                }
            }
        }

        //resolve superclass fully qualified name
        String superClassName = null;
        if (classDecl.getAttributes().contains("superClass")) {
            String rawSuper = classDecl.get("superClass");
            superClassName = rawSuper;

            if (rawSuper.equals(className)) {
                reports.add(newError(classDecl,
                        "Class '" + className + "' cannot extend itself."));
            }

            for (String imp : this.imports) {
                if (imp.endsWith("." + rawSuper) || imp.equals(rawSuper)) {
                    superClassName = imp;
                    break;
                }
            }
        }

        //Cehck if found in imports
        if (classDecl.getAttributes().contains("superClass")) {
            String rawSuper = classDecl.get("superClass");
            superClassName = rawSuper;

            boolean foundInImports = false;
            for (String imp : this.imports) {
                if (imp.endsWith("." + rawSuper) || imp.equals(rawSuper)) {
                    superClassName = imp;
                    foundInImports = true;
                    break;
                }
            }

            if (!foundInImports && !declaredClasses.containsKey(rawSuper)
                    && !importer.isImplicitImport(rawSuper)) {
                reports.add(newError(classDecl, "Superclass '" + rawSuper + "' is not imported."));
            }
        }


        //build fields and methods
        var fields = buildFields(classDecl);
        var methods = buildMethods(classDecl);

        //Instantiate table
        var symbolTable = new JmmSymbolTable(imports, fullyQualifiedName, superClassName, fields, methods, importer);

        return new SymbolTableBuilderResult(symbolTable, reports);
    }

    private List<MethodSymbol> buildMethods(JmmNode classDecl) {

        return classDecl.getChildren(METHOD_DECL).stream()
                .map(this::buildMethod)
                .toList();

    }

    private MethodSymbol buildMethod(JmmNode method) {
        var methodName = method.get("name");
        var returnType = buildType(method.getChildren(TYPE).get(0));

        //Process parameters checks for duplicates
        List<Symbol> params = new ArrayList<>();
        Set<String> paramNames = new HashSet<>();

        for (JmmNode param : method.getChildren(PARAM)) {
            JmmType type = buildType(param.getChildren(TYPE).get(0));
            String name = param.get("name");

            if (paramNames.contains(name)) {
                reports.add(newError(param, "Parameter '" + name + "' is already declared."));
            } else {
                paramNames.add(name);
                params.add(new Symbol(type, name));
            }
        }

        //process local variables checks for duplicates
        List<Symbol> locals = new ArrayList<>();
        Set<String> localNames = new HashSet<>();

        for (JmmNode varDecl : method.getChildren(VAR_DECL)) {
            JmmType type = buildType(varDecl.getChildren(TYPE).get(0));
            String name = varDecl.get("name");

            if (localNames.contains(name) || paramNames.contains(name)) {
                reports.add(newError(varDecl, "Local variable '" + name + "' is already declared."));
            } else {
                localNames.add(name);
                locals.add(new Symbol(type, name));
            }
        }

        // extract modifiers
        var visibility = Visibility.PACKAGE_PROTECTED; // default when no modifier
        if (method.getAttributes().contains("visibility")) {
            String visStr = method.get("visibility");
            visibility = switch (visStr) {
                case "public" -> Visibility.PUBLIC;
                case "private" -> Visibility.PRIVATE;
                case "protected" -> Visibility.PROTECTED;
                default -> visibility;
            };
        }

        boolean isStatic = method.getAttributes().contains("isStatic");

        return new MethodSymbol(methodName, returnType, params, locals, isStatic, visibility);
    }


}
