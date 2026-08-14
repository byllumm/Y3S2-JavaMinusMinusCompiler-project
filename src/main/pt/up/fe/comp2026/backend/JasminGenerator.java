package pt.up.fe.comp2026.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.ArrayType;
import org.specs.comp.ollir.type.BuiltinKind;
import org.specs.comp.ollir.type.BuiltinType;
import org.specs.comp.ollir.type.ClassType;

import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp2026.optimization.OptUtils;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Generates Jasmin code from an OllirResult.
 * <p>
 * One JasminGenerator instance per OllirResult.
 */
public class JasminGenerator {

    private static final String NL = "\n";
    private static final String TAB = "   ";

    private final OllirResult ollirResult;

    private List<Report> reports;

    private String code;

    private Method currentMethod;

    boolean isInsideAssignment;

    private final JasminUtils types;
    private OptUtils utils;
    private final FunctionClassMap<TreeNode, String> generators;

    public JasminGenerator(OllirResult ollirResult) {
        this.ollirResult = ollirResult;

        reports = new ArrayList<>();
        code = null;
        currentMethod = null;
        isInsideAssignment = false;

        types = new JasminUtils(ollirResult);
        // Initialize everytime we start a method
        utils = null;
        this.generators = new FunctionClassMap<>();
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
        generators.put(UnaryOpInstruction.class, this::generateUnaryOp);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(OpCondInstruction.class, this::generateOpCond);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(ArrayOperand.class, this::generateArrayOperand);
        generators.put(CallInstruction.class, this::generateCall);
    }


    private String apply(TreeNode node) {
        var code = new StringBuilder();

        // Print the corresponding OLLIR code as a comment
        //code.append("; ").append(node).append(NL);

        code.append(generators.apply(node));

        return code.toString();
    }

    public List<Report> getReports() {
        return reports;
    }

    public String build() {

        // This way, build is idempotent
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }

        return code;
    }


    private String generateClassUnit(ClassUnit classUnit) {

        var code = new StringBuilder();

        // generate class name
        var nameWithPackage = ollirResult.getOllirClass().getClassFullyQualifiedName().replace('.', '/');
        code.append(".class public ").append(nameWithPackage).append(NL).append(NL);

        String superClass = classUnit.getSuperClass();
        var fullSuperClass =  "java/lang/Object";

        if (superClass != null && !superClass.equals("Object")) {
            fullSuperClass = superClass.replace(".", "/");

            //for some classes that dont need import like java.lang
            if (superClass.equals("Exception")) {
                fullSuperClass = "java/lang/Exception";
            }

            for (String importStr : classUnit.getImports()) {
                String importedClassName = importStr.substring(importStr.lastIndexOf(".") + 1);
                if (importedClassName.equals(superClass)) {
                    fullSuperClass = importStr.replace(".", "/");
                    break;
                }
            }
        }

        code.append(".super ").append(fullSuperClass).append(NL);

        for (var field : ollirResult.getOllirClass().getFields()) {
            var modifier = field.getFieldAccessModifier() == AccessModifier.DEFAULT
                    ? "public "
                    : types.getModifier(field.getFieldAccessModifier());

            var fieldName = field.getFieldName();
            var fieldType = types.getTypeDescriptor(field.getFieldType());

            code.append(".field ").append(modifier).append("'").append(fieldName).append("' ").append(fieldType).append(NL);
        }

        code.append(NL);

        for (var method : ollirResult.getOllirClass().getMethods()) {
            code.append(apply(method));
        }

        return code.toString();
    }

    private String generateMethod(Method method) {
        //System.out.println("STARTING METHOD " + method.getMethodName());
        // set method
        currentMethod = method;

        // Initialize utils, to have fresh labels
        utils = new OptUtils(null);

        var code = new StringBuilder();

        //if default we ommit the modifier
        var modifier = method.getMethodAccessModifier() == AccessModifier.DEFAULT ? "" : types.getModifier(method.getMethodAccessModifier());

        if (method.isConstructMethod() || method.getMethodName().equals("<init>") || method.getMethodName().equals("construct")) {
            modifier = "public ";
        }

        var staticMod = method.isStaticMethod() ? "static " : "";

        var methodName = method.getMethodName();

        var params = method.getParams().stream()
                .map(p -> types.getTypeDescriptor(p.getType()))
                .collect(Collectors.joining());

        var returnType = types.getTypeDescriptor(method.getReturnType());

        code.append("\n.method ").append(modifier)
                .append(staticMod)
                .append(methodName)
                .append("(" + params + ")" + returnType).append(NL);


        var bodyCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            var instCode = new StringBuilder();

            for (var entry : currentMethod.getLabels().entrySet()) {
                if (entry.getValue().equals(inst)) {
                    instCode.append(entry.getKey()).append(":").append(NL);
                }
            }

            instCode.append(apply(inst));

            //pop the return value from the stack if we call a non-void method thats not part of an assignment
            if (inst instanceof CallInstruction callInst) {
                String ret = types.getTypeDescriptor(callInst.getReturnType());

                if (!ret.equals("V")) {
                    instCode.append("pop").append(NL);
                }
            }

            var formattedCode = StringLines.getLines(instCode.toString()).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));


            bodyCode.append(formattedCode);
        }

        // Add limits
        int localsLimit = computeLocals(method);
        int stackLimit = computeStack(method);
        code.append(TAB).append(".limit stack ").append(stackLimit).append(NL);
        code.append(TAB).append(".limit locals ").append(localsLimit).append(NL);

        code.append(TAB).append(bodyCode);

        if (returnType.equals("V")) {
            var insts = method.getInstructions();
            if (insts.isEmpty() || !(insts.get(insts.size() - 1) instanceof ReturnInstruction)) {
                code.append(TAB).append("return").append(NL);
            }
        }

        code.append(".end method\n");
        //System.out.println("METHOD:\n" + code);
        // unset method
        currentMethod = null;
        //System.out.println("ENDING METHOD " + method.getMethodName());
        return code.toString();
    }

    private int computeLocals(Method method) {
        int maxReg = -1;
        for (var descriptor : method.getVarTable().values()) {
            int reg = descriptor.getVirtualReg();
            if (reg > maxReg) {
                maxReg = reg;
            }
        }
        return maxReg + 1;
    }


    private int computeStack(Method method) {
        int max = 0;
        for (var inst : method.getInstructions()) {
            int peak = stackPeak(inst);
            if (peak > max) max = peak;
        }
        return max;
    }

    //For arrays
    private int elementPeak(Element element) {
        if (element instanceof ArrayOperand arrayOp) {
            //pushing the array reference and all indices
            return 1 + arrayOp.getIndexOperands().size();
        }
        return 1; // Standard operands 1 slot
    }


    // Returns the maximum stack depth reached (peak) while executing this instruction,
    private int stackPeak(Instruction inst) {
        if (inst instanceof AssignInstruction assign) {
            var lhs = assign.getDest();
            var rhs = assign.getRhs();


            if (!(lhs instanceof ArrayOperand) && rhs instanceof BinaryOpInstruction binOp) {
                var opType = binOp.getOperation().getOpType();
                if (opType == OperationType.ADD || opType == OperationType.SUB) {
                    var left = binOp.getLeftOperand();
                    var right = binOp.getRightOperand();
                    var operand = (Operand) lhs;

                    //used to check if theres an instruction like x = x + 1 (left match) ou x = 1 + x (right match)
                    boolean leftMatch = left instanceof Operand lOp && lOp.getName().equals(operand.getName()) && right instanceof LiteralElement;
                    boolean rightMatch = left instanceof LiteralElement && right instanceof Operand rOp && rOp.getName().equals(operand.getName());

                    if ((leftMatch || rightMatch) && !operand.getName().startsWith("tmp")) {
                        try {
                            String litVal = left instanceof LiteralElement lLit ? lLit.getLiteral() : ((LiteralElement) right).getLiteral();
                            Integer.parseInt(litVal);
                            return 0;
                        } catch (NumberFormatException e) {}
                    }
                }
            }

            if (lhs instanceof ArrayOperand arrayOp) {
                //ref, index(es), value (peak = 1 + indices + 1)
                return elementPeak(arrayOp) + rhsPeak(rhs);
            }

            //"peak" is the peak of loading the rhs
            return rhsPeak(rhs);
        }

        if (inst instanceof ReturnInstruction ret) {
            return ret.getOperand().isPresent() ? elementPeak(ret.getOperand().get()) : 0;
        }

        if (inst instanceof CallInstruction call) {
            return callPeak(call);
        }

        if (inst instanceof PutFieldInstruction putField) {
            // push object ref (+1), push value (+1) (peak = 2)
            return 2;
        }

        if (inst instanceof GetFieldInstruction getField) {
            // push object ref (+1), getfield pops and pushes (peak = 1)
            return 1;
        }

        if (inst instanceof SingleOpCondInstruction condInst) {
            // push the condition value (peak = 1)
            return rhsPeak(condInst.getCondition());
        }
        if (inst instanceof OpCondInstruction condInst) {
            return rhsPeak(condInst.getCondition());
        }

        if (inst instanceof GotoInstruction) {
            return 0;
        }

        return 0;
    }

    // Peak stack depth caused by loading an rhs value (starting from 0)
    private int rhsPeak(Instruction rhs) {
        if (rhs instanceof BinaryOpInstruction) {
            // push left (+1), push right (+1)
            return 2;
        }

        if (rhs instanceof UnaryOpInstruction) {
            // push operand (+1), iconst_1 (+1)
            return 2;
        }

        if (rhs instanceof SingleOpInstruction singleOp) {
            return elementPeak(singleOp.getSingleOperand());
        }

        if (rhs instanceof CallInstruction call) {
            return callPeak(call);
        }

        if (rhs instanceof GetFieldInstruction) {
            return 1; // push ref, getfield swaps
        }

        if (rhs instanceof NewInstruction newInst) {
            if (newInst.getReturnType() instanceof ClassType) return 1;
            return Math.max(2, newInst.getArguments().size()); // push size + newarray
        }

        return 1;
    }

    private int callPeak(CallInstruction call) {
        String kind = call.getInvocationKind().toLowerCase();
        int peak = 0;
        if (!kind.equals("invokestatic")) peak++; // push object ref
        peak += call.getArguments().size(); // push arguments

        return Math.max(peak, 1); // at minimum 1 if there's a return value
    }



    private String generateAssign(AssignInstruction assign) {
        try {
            isInsideAssignment = true;

            var code = new StringBuilder();

            // store value in the stack in destination
            var lhs = assign.getDest();

            if (lhs instanceof ArrayOperand arrayOp) {
                var reg = currentMethod.getVarTable().get(arrayOp.getName());
                if (reg == null) {
                    throw new RuntimeException("Array '" + arrayOp.getName() + "' not found in var table for method: " + currentMethod.getMethodName());
                }

                // load array reference
                code.append(types.getLoad(reg)).append(NL);

                var indices = arrayOp.getIndexOperands();
                for (int i = 0; i < indices.size(); i++) {
                    code.append(apply(indices.get(i)));

                    if (i < indices.size() - 1) {
                        code.append("aaload").append(NL);
                    }
                }

                code.append(apply(assign.getRhs()));

                //store value into array
                // types.getTypePrefix() returns 'a' for inner arrays and 'i' for integers
                // Appending "astore" dynamically creates "aastore" or "iastore"
                var prefix = types.getTypePrefix(arrayOp.getType());
                code.append(prefix).append("astore").append(NL);

                return code.toString();
            }

            // Assume Operand
            var operand = (Operand) lhs;

            // get register
            var reg = currentMethod.getVarTable().get(operand.getName());

            if (reg == null) {
                throw new RuntimeException("Variable '" + operand.getName()
                        + "' not found in var table for method: "
                        + currentMethod.getMethodName()
                        + ". Available: " + currentMethod.getVarTable().keySet());
            }

            if(assign.getRhs() instanceof BinaryOpInstruction binOp) {
                var opType = binOp.getOperation().getOpType();

                if (opType == OperationType.ADD || opType == OperationType.SUB) {
                    var left = binOp.getLeftOperand();
                    var right = binOp.getRightOperand();

                    Operand varOp = null;
                    LiteralElement lit = null;

                    if (left instanceof Operand lOp && lOp.getName().equals(operand.getName()) && right instanceof LiteralElement rLit) {
                        varOp = lOp;
                        lit = rLit;
                    } else if (left instanceof LiteralElement lLit && right instanceof Operand rOp && rOp.getName().equals(operand.getName())) {
                        varOp = rOp;
                        lit = lLit;
                    }

                    if (varOp != null && lit != null && !operand.getName().startsWith("tmp") && (opType != OperationType.SUB || left == varOp)) {
                        if (operand.getClass() == Operand.class && varOp.getClass() == Operand.class) {
                            try {
                                int val = Integer.parseInt(lit.getLiteral());
                                if (opType == OperationType.SUB) {
                                    val = -val;
                                }

                                if (val >= -32768 && val <= 32767) {
                                    return "iinc " + reg.getVirtualReg() + " " + val + NL;
                                }
                            } catch (NumberFormatException e) {
                                // Ignore if isnt an integer
                            }
                        }
                    }
                }
            }

            code.append(apply(assign.getRhs()));
            code.append(types.getStore(reg)).append(NL);

            return code.toString();
        } finally {
            isInsideAssignment = false;
        }
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        return apply(singleOp.getSingleOperand());
    }

    private String generateLiteral(LiteralElement literal) {
        String litValue = literal.getLiteral();

        try {
            int val = Integer.parseInt(litValue);

            if (val >= -1 && val <= 5) {
                if (val == -1) return "iconst_m1" + NL;
                return "iconst_" + val + NL;
            } else if (val >= -128 && val <= 127) {
                return "bipush " + val + NL;
            } else if (val >= -32768 && val <= 32767) {
                return "sipush " + val + NL;
            }
        } catch (NumberFormatException e) {
            // fallback again if it isnt an integer
        }

        return "ldc " + litValue + NL;
    }


    private String generateOperand(Operand operand) {
        // intercepts and sends to the correct generator
        if (operand instanceof ArrayOperand arrayOp) {
            return generateArrayOperand(arrayOp);
        }

        var reg = currentMethod.getVarTable().get(operand.getName());

        if (reg == null) {
            throw new RuntimeException("Variable '" + operand.getName()
                    + "' not found in var table for method: "
                    + currentMethod.getMethodName());
        }

        return types.getLoad(reg) + NL;
    }

    private String generateUnaryOp(UnaryOpInstruction unaryOp) {

        var code = new StringBuilder();

        code.append(apply(unaryOp.getOperand()));

        var opType = unaryOp.getOperation().getOpType();

        switch (opType) {
            case LOGICAL_NOT, BITWISE_NOT -> {
                code.append("iconst_1").append(NL);
                code.append("ixor").append(NL);
            }
            case SUB -> code.append("ineg").append(NL);

            default -> throw new NotImplementedException(opType);
        }

        return code.toString();
    }

    private String generateSingleOpCond(SingleOpCondInstruction condInst) {
        var code = new StringBuilder();

        code.append(apply(condInst.getCondition()));

        code.append("ifne ").append(condInst.getLabel()).append(NL);

        return code.toString();
    }

    private String generateGoto(GotoInstruction gotoInst) {
        return "goto " + gotoInst.getLabel() + NL;
    }

    private void generateComparison(StringBuilder code, String branchInst) {
        String trueLabel = "label_" + utils.nextLabel();
        String endLabel = "label_" + utils.nextLabel();

        // If the condition is met, jump to trueLabel
        code.append(branchInst).append(" ").append(trueLabel).append(NL);

        // False case push 0 and jump to end
        code.append("iconst_0").append(NL);
        code.append("goto ").append(endLabel).append(NL);

        // True case push 1
        code.append(trueLabel).append(":").append(NL);
        code.append("iconst_1").append(NL);

        code.append(endLabel).append(":").append(NL);
    }

    private String generateBinaryOp(BinaryOpInstruction binaryOp) {

        var code = new StringBuilder();

        // load values on the left and on the right
        code.append(apply(binaryOp.getLeftOperand()));
        code.append(apply(binaryOp.getRightOperand()));

        var typePrefix = types.getTypePrefix(binaryOp.getOperation().getTypeInfo());
        var opType = binaryOp.getOperation().getOpType();

        // apply operation
        switch (opType) {
            case ADD -> code.append(typePrefix).append("add").append(NL);
            case SUB -> code.append(typePrefix).append("sub").append(NL);
            case MUL -> code.append(typePrefix).append("mul").append(NL);
            case DIV -> code.append(typePrefix).append("div").append(NL);
            case REM -> code.append(typePrefix).append("rem").append(NL);

            case LOGICAL_AND, BITWISE_AND -> code.append(typePrefix).append("and").append(NL);
            case LOGICAL_OR, BITWISE_OR -> code.append(typePrefix).append("or").append(NL);

            case LTH -> generateComparison(code, "if_icmplt");
            case GTH -> generateComparison(code, "if_icmpgt");
            case LTE -> generateComparison(code, "if_icmple");
            case GTE -> generateComparison(code, "if_icmpge");
            case EQ -> generateComparison(code, "if_icmpeq");
            case NEQ -> generateComparison(code, "if_icmpne");

            default -> throw new NotImplementedException(opType);
        };

        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        var returnType = returnInst.getReturnType();

        var typePrefix = types.getTypePrefix(returnType);

        // Load operand into the stack, if present
        returnInst.getOperand().ifPresent(op -> code.append(apply(op)));

        code.append(typePrefix).append("return").append(NL);

        return code.toString();
    }

    private String generateGetField(GetFieldInstruction getField) {
        var code = new StringBuilder();

        code.append(apply(getField.getObject()));

        var operand = getField.getField();
        var fieldName = operand.getName();
        var fieldType = types.getTypeDescriptor(operand.getType());

        var classType = (ClassType) getField.getObject().getType();
        var className = classType.getName();

        // The class name might be "this" or the simple name of the current class
        if (className.equals("this") || className.equals(ollirResult.getOllirClass().getClassName())) {
            className = ollirResult.getOllirClass().getClassFullyQualifiedName().replace(".", "/");
        }

        code.append("getfield ").append(className).append("/").append(fieldName).append(" ").append(fieldType).append(NL);

        return code.toString();
    }

    private String generatePutField(PutFieldInstruction putField) {
        var code = new StringBuilder();

        code.append(apply(putField.getObject()));

        code.append(apply(putField.getValue()));

        var operand = putField.getField();
        var fieldName = operand.getName();
        var fieldType = types.getTypeDescriptor(operand.getType());

        var classType = (ClassType) putField.getObject().getType();
        var className = classType.getName();

        // The class name might be "this" or the simple name of the current class
        if (className.equals("this") || className.equals(ollirResult.getOllirClass().getClassName())) {
            className = ollirResult.getOllirClass().getClassFullyQualifiedName().replace(".", "/");
        }

        code.append("putfield ").append(className).append("/").append(fieldName).append(" ").append(fieldType).append(NL);

        return code.toString();
    }

    private String generateOpCond(OpCondInstruction condInst) {
        var code = new StringBuilder();

        var rawCondition = condInst.getCondition();
        var label = condInst.getLabel();

        //evaluate non binary cond and jump if true (ifne != 0)
        if (!(rawCondition instanceof BinaryOpInstruction condition)) {
            code.append(apply(rawCondition));
            code.append("ifne ").append(label).append(NL);

            return code.toString();
        }

        //get the operand
        var left = condition.getLeftOperand();
        var right = condition.getRightOperand();

        var opType = condition.getOperation().getOpType();

        //when we are comparing with 0 we use "cheaper instructins"
        if (right instanceof LiteralElement lit && lit.getLiteral().equals("0") && isComparison(opType)) {
            code.append(apply(left)); //only load the left (right is 0)

            String branchInst = switch (opType) {
                case LTH -> "iflt";
                case LTE -> "ifle";
                case GTH -> "ifgt";
                case GTE -> "ifge";
                case EQ  -> "ifeq";
                case NEQ -> "ifne";

                default -> throw new NotImplementedException(opType);
            };

            code.append(branchInst).append(" ").append(label).append(NL);

            return code.toString();
        }

        //when its not a comparison (and/or) the cond is bool
        if (!isComparison(opType)) {
            code.append(apply(condition));
            code.append("ifne ").append(label).append(NL);

            return code.toString();
        }

        //else we load both operands
        code.append(apply(left));
        code.append(apply(right));

        String branchInst = switch (opType) {
            case LTH -> "if_icmplt";
            case LTE -> "if_icmple";
            case GTH -> "if_icmpgt";
            case GTE -> "if_icmpge";
            case EQ  -> "if_icmpeq";
            case NEQ -> "if_icmpne";

            default -> throw new NotImplementedException(opType);
        };

        code.append(branchInst).append(" ").append(label).append(NL);

        return code.toString();
    }

    private boolean isComparison(OperationType opType) {
        return switch (opType) {
            case LTH, LTE, GTH, GTE, EQ, NEQ -> true;

            default -> false;
        };
    }

    //Array Methods

    private String generateNew(NewInstruction newInst) {
        var code = new StringBuilder();

        if (newInst.getReturnType() instanceof ArrayType arrayType) {

            // multidimensional
            var args = newInst.getArguments();

            if (args.size() == 1 && arrayType.getNumDimensions() == 1) {
                // push size and create
                code.append(apply(args.get(0)));
                code.append("newarray int").append(NL);
            }

            else {
                // Push all sizes to the stack
                for (var arg : args) {
                    code.append(apply(arg));
                }

                //descriptor signature
                String desc = types.getTypeDescriptor(newInst.getReturnType());

                // multi new array and the number of dimensions
                code.append("multianewarray ").append(desc).append(" ").append(args.size()).append(NL);
            }

        }

        else if (newInst.getReturnType() instanceof ClassType classType) {
            var className = classType.getName();
            className = types.getFullyQualifiedClassName(className).replace(".", "/");

            code.append("new ").append(className).append(NL);
        }
        return code.toString();
    }


    private String generateCall(CallInstruction callInst) {
        var code = new StringBuilder();
        var invocationKind = callInst.getInvocationKind().toLowerCase();

        if (invocationKind.equals("invokestatic")) {
            //push arguments
            for (var arg : callInst.getArguments()) {
                code.append(apply(arg));
            }

            //Resolve class name
            String className = ((Operand) callInst.getCaller()).getName();
            className = types.getFullyQualifiedClassName(className).replace(".", "/");
            String methodName = ((LiteralElement) callInst.getMethodName()).getLiteral().replace("\"", "");

            // resolve signature
            String params = callInst.getArguments().stream()
                    .map(p -> types.getTypeDescriptor(p.getType()))
                    .collect(Collectors.joining());
            String ret = types.getTypeDescriptor(callInst.getReturnType());

            code.append("invokestatic ").append(className).append("/").append(methodName).append("(").append(params).append(")").append(ret).append(NL);
        }

        else if (invocationKind.equals("invokevirtual") || invocationKind.equals("invokespecial")) {
            // push caller first arguments onnly secons
            code.append(apply(callInst.getCaller()));

            for (var arg : callInst.getArguments()) {
                code.append(apply(arg));
            }

            // Class Name also handling 'this'
            String className = ((ClassType) callInst.getCaller().getType()).getName();
            if (className.equals("this") || className.equals(ollirResult.getOllirClass().getClassName())) {
                className = ollirResult.getOllirClass().getClassFullyQualifiedName();
            }

            else {
                className = types.getFullyQualifiedClassName(className);

                if (className.equals("Object")) {
                    className = "java/lang/Object";
                } else if (className.equals("Exception")) {
                    className = "java/lang/Exception";
                }
            }
            className = className.replace(".", "/");

            String methodName = ((LiteralElement) callInst.getMethodName()).getLiteral().replace("\"", "");

            //Resolve signature
            String params = callInst.getArguments().stream()
                    .map(p -> types.getTypeDescriptor(p.getType()))
                    .collect(Collectors.joining());
            String ret = types.getTypeDescriptor(callInst.getReturnType());

            code.append(invocationKind).append(" ").append(className).append("/").append(methodName).append("(").append(params).append(")").append(ret).append(NL);
        }

        else if (invocationKind.equals("arraylength")) {
            // push array reference for arguments or caller
            if (callInst.getArguments() != null && !callInst.getArguments().isEmpty()) {
                code.append(apply(callInst.getArguments().get(0)));
            }

            else if (callInst.getCaller() != null) {
                code.append(apply(callInst.getCaller()));
            }
            code.append("arraylength").append(NL);
        }

        return code.toString();
    }

    private String generateArrayLength(ArrayLengthInstruction lengthInst) {
        var code = new StringBuilder();

        if (lengthInst.getArguments() != null && !lengthInst.getArguments().isEmpty()) {
            code.append(apply(lengthInst.getArguments().get(0)));
        } else if (lengthInst.getCaller() != null) {
            code.append(apply(lengthInst.getCaller()));
        }

        // emit arraylength to pop ref and push int
        code.append("arraylength").append(NL);

        return code.toString();
    }

    private String generateArrayOperand(ArrayOperand arrayOp) {
        var code = new StringBuilder();

        // array reference
        var reg = currentMethod.getVarTable().get(arrayOp.getName());
        code.append(types.getLoad(reg)).append(NL);

        // index
        var indices = arrayOp.getIndexOperands();
        for (int i = 0; i < indices.size(); i++) {
            code.append(apply(indices.get(i)));

            //inner array reference if not the last
            if (i < indices.size() - 1) {
                code.append("aaload").append(NL);
            }
        }

        //integer use: 'iaload'
        //inner array: 'aaload'
        var prefix = types.getTypePrefix(arrayOp.getType());
        code.append(prefix).append("aload").append(NL);

        return code.toString();
    }

}