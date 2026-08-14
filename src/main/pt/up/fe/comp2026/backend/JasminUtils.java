package pt.up.fe.comp2026.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.HashMap;
import java.util.Map;

public class JasminUtils {

    private final OllirResult ollirResult;

    private final Map<String, String> fullClassnames;

    private final Importer importer;

    public JasminUtils(OllirResult ollirResult) {
        this.ollirResult = ollirResult;
        this.importer = Importer.fromThisClassPath();
        // Build imports table
        fullClassnames = new HashMap<>();

        // Predefined classnames
        fullClassnames.put("this", ollirResult.getOllirClass().getClassName());
        // This will be get caught as STRING OLLIR element type.
        // And classes cannot be named String, since it is an OLLIR reserved keyword
        //imports.put("String", "java/lang/String");

        // Force String to resolve to its fully qualified internal path
        fullClassnames.put("String", "java/lang/String");

        //same with object
        fullClassnames.put("Object", "java/lang/Object");

        for (var fullImport : ollirResult.getOllirClass().getImports()) {
            var splitted = fullImport.split("\\.");

            // Last element will be the key
            var key = splitted[splitted.length - 1];
            fullClassnames.put(key, fullImport.replace('.', '/'));
        }
    }



    public String getTypePrefix(Type type) {

        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32, BOOLEAN -> "i";
                case VOID -> "";
                default -> "a";
            };
        }

        else if (type instanceof ArrayType || type instanceof ClassType) {
            return "a";
        }

        return "a";
    }

    public String getTypeDescriptor(Type type) {

        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "I";
                case BOOLEAN -> "Z";
                case VOID -> "V";
                case STRING -> "Ljava/lang/String;";
            };
        }

        else if (type instanceof ArrayType arrayType) {
            StringBuilder desc = new StringBuilder();
            for (int i = 0; i < arrayType.getNumDimensions(); i++)
            {
                desc.append("[");
            }
            desc.append(getTypeDescriptor(arrayType.getElementType()));
            return desc.toString();
        }

        else if (type instanceof ClassType classType) {
            String className = getFullyQualifiedClassName(classType.getName());
            return "L" + className + ";";
        }

        throw new RuntimeException("Not implemented for element type '" + type + "'");
    }




    public String getModifier(AccessModifier accessModifier) {
        return accessModifier.name().toLowerCase() + " ";
    }

    public String getLoad(Descriptor reg) {
        var prefix = getTypePrefix(reg.getVarType());
        int value = reg.getVirtualReg();

        //register until 3 use "_" bigger than that dont use it
        String under = (value >= 0 && value <= 3) ? "_" : " ";

        return prefix + "load" + under + value;
    }

    public String getStore(Descriptor reg) {
        var prefix = getTypePrefix(reg.getVarType());
        int value = reg.getVirtualReg();

        String under  = (value >= 0 && value <= 3) ? "_" : " ";

        return prefix + "store" + under  + value;
    }

    public String getFullyQualifiedClassName(String className) {
        if (fullClassnames.containsKey(className)) {
            return fullClassnames.get(className);
        }

        if (className.equals(ollirResult.getOllirClass().getClassName())) {
            return ollirResult.getOllirClass().getClassFullyQualifiedName().replace(".", "/");
        }

        return className.replace(".", "/");
    }
}
