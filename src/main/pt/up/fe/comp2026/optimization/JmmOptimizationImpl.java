package pt.up.fe.comp2026.optimization;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.ollir.JmmOptimization;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.ReportType;
import pt.up.fe.comp.jmm.report.Stage;


import java.util.*;

public class JmmOptimizationImpl implements JmmOptimization {

    @Override
    public OllirResult toOllir(JmmSemanticsResult semanticsResult) {

        var optimizedAst = transformAst(semanticsResult);

        // Create visitor that will generate the OLLIR code
        var visitor = new OllirGeneratorVisitor(optimizedAst.getSymbolTable());

        // Visit the AST and obtain OLLIR code
        var ollirCode = visitor.visit(optimizedAst.getRootNode());

        var result = new OllirResult(optimizedAst, ollirCode, new ArrayList<>());

//        System.out.println("\nOLLIR:\n\n" + ollirCode);

        return transformOllir(result);
    }

    @Override
    public JmmSemanticsResult transformAst(JmmSemanticsResult semanticsResult) {

        var forTransformer = new ForToWhileTransformer();
        forTransformer.visit(semanticsResult.getRootNode());

        var doWhileTransformer = new DoWhileToWhileTransformer();
        doWhileTransformer.visit(semanticsResult.getRootNode());
        
        boolean optimize = Boolean.parseBoolean(semanticsResult.config().getOrDefault("optimize", "false"));
        System.out.println("OPTIMIZE FLAG IS: " + optimize);
        if (optimize) {
            boolean changed = true;
            while (changed) {
                changed = false;
                
                var propVisitor = new ConstantPropagationVisitor();
                propVisitor.visit(semanticsResult.getRootNode(), null);
                if (propVisitor.hasMutatedTree) {
                    changed = true;
                }

                var foldingVisitor = new ConstantFoldingVisitor();
                foldingVisitor.visit(semanticsResult.getRootNode());
                if (foldingVisitor.hasMutatedTree) {
                    changed = true;
                }

                var branchVisitor = new BranchEliminationVisitor();
                branchVisitor.visit(semanticsResult.getRootNode());
                if (branchVisitor.hasMutatedTree) {
                    changed = true;
                }

                var deadCodeVisitor = new DeadCodeEliminationVisitor();
                deadCodeVisitor.visit(semanticsResult.getRootNode(), new java.util.HashSet<>());
                if (deadCodeVisitor.hasMutatedTree) {
                    changed = true;
                }
            }
        }

        return semanticsResult;
    }

    @Override
    public OllirResult transformOllir(OllirResult ollirResult) {

        String rValue = ollirResult.config().getOrDefault("registerAllocation",
                ollirResult.config().getOrDefault("r", "-1"));
        int r = Integer.parseInt(rValue);

        if (r == -1) {
            return ollirResult;
        }

        if (ollirResult.config().getOrDefault("debug", "false").equals("true")) {
            System.out.println("OLLIR CODE:");
            System.out.println(ollirResult.getOllirCode());
        }

        var ollirClass = ollirResult.getOllirClass();

        ollirClass.buildCFGs();

        for (var method : ollirClass.getMethods()) {
            if (method.getInstructions().isEmpty()) continue;

            Map<Instruction, Set<String>> def = new HashMap<>();
            Map<Instruction, Set<String>> use = new HashMap<>();

            buildDefUse(method, def, use);

            Map<Instruction, Set<String>>[] inOut = computeLiveness(method, def, use);
            Map<Instruction, Set<String>> in = inOut[0];
            Map<Instruction, Set<String>> out = inOut[1];

            Map<String, Set<String>> interferenceGraph = buildInterferenceGraph(method.getInstructions(), def, in, out);

            colorGraph(method, interferenceGraph, r, ollirResult.reports());
        }

        return ollirResult;
    }

    private boolean isTemporary(String var) {
        return var.startsWith("tmp");
    }

    private String normalize(String name) {
        if (name == null) return null;

        int dot = name.indexOf('.');
        if (dot > 0) return name.substring(0, dot);

        return name;
    }

    private void buildDefUse(Method method, Map<Instruction, Set<String>> def, Map<Instruction, Set<String>> use) {
        for (Instruction inst : method.getInstructions()) {
            Set<String> defSet = new HashSet<>();
            Set<String> useSet = new HashSet<>();

            extractDefUse(inst, defSet, useSet);

            def.put(inst, defSet);
            use.put(inst, useSet);
        }
    }

    private void extractDefUse(Instruction inst, Set<String> def, Set<String> use) {
        if (inst instanceof AssignInstruction assign) {
            collectDef(assign.getDest(), def);
            collectUseInst(assign.getRhs(), use);
        }

        else if (inst instanceof  CallInstruction call) {
            if (call.getCaller() instanceof Operand op) {
                use.add(normalize(op.getName()));
            }

            for (var arg: call.getArguments()) {
                collectUse(arg, use);
            }
        }

        else if (inst instanceof PutFieldInstruction putField) {
            collectUse(putField.getObject(), use);
            collectUse(putField.getValue(), use);
        }

        else if (inst instanceof CondBranchInstruction condBranch) {
            collectUseInst(condBranch.getCondition(), use);

            if (condBranch.getOperands() != null) {
                for (var op : condBranch.getOperands()) {
                    collectUse(op, use);
                }
            }
        }

        else if (inst instanceof ReturnInstruction ret) {
            ret.getOperand().ifPresent(op ->
                    collectUse(op, use)
            );
        }

        else if (inst instanceof SingleOpInstruction single) {
            collectUse(single.getSingleOperand(), use);
        }
    }

    private void collectDef(Element elem, Set<String> def) {
        if (elem instanceof Operand op) {
            String name = normalize(op.getName());

            if(!name.equals("this")) {
                def.add(name);
            }
        }
    }

    private void collectUse(Element elem, Set<String> use) {
        if (elem == null) return;

        if (elem instanceof LiteralElement) return;

        if (elem instanceof Operand op) {
            String name = normalize(op.getName());

            if (!name.equals("this")) {
                use.add(name);
            }
            return;
        }

        if (elem instanceof ArrayOperand arr) {
            use.add(normalize(arr.getName()));

            for (var idx : arr.getIndexOperands()) {
                collectUse(idx, use);
            }
            return;
        }
    }

    private void collectUseInst(Instruction inst, Set<String> use) {

        if (inst == null) return;

        if (inst instanceof BinaryOpInstruction bin) {
            collectUse(bin.getLeftOperand(), use);
            collectUse(bin.getRightOperand(), use);
        }

        else if (inst instanceof UnaryOpInstruction unary) {
            collectUse(unary.getOperand(), use);
        }

        else if (inst instanceof CallInstruction call) {

            collectUse(call.getCaller(), use);

            for (var arg : call.getArguments()) {
                collectUse(arg, use);
            }
        }

        else if (inst instanceof GetFieldInstruction getField) {
            collectUse(getField.getObject(), use);
        }

        else if (inst instanceof ReturnInstruction ret) {
            ret.getOperand().ifPresent(op ->
                    collectUse(op, use)
            );
        }

        else if (inst instanceof SingleOpInstruction single) {
            collectUse(single.getSingleOperand(), use);
        }
    }

    private Map<Instruction, Set<String>>[] computeLiveness(Method method, Map<Instruction, Set<String>> def, Map<Instruction, Set<String>> use) {
        Map<Instruction, Set<String>> in = new HashMap<>();
        Map<Instruction, Set<String>> out = new HashMap<>();

        for(Instruction inst : method.getInstructions()) {
            in.put(inst, new HashSet<>());
            out.put(inst, new HashSet<>());
        }

        boolean changed = true;
        while (changed) {
            changed = false;

            var instructions = method.getInstructions();

            for (int i = instructions.size() - 1; i >= 0; i--) {
                Instruction inst = instructions.get(i);

                Set<String> newOut = new HashSet<>();
                for (Instruction succ : inst.getSuccessorsAsInst()) {
                    if (in.containsKey(succ)) {
                        newOut.addAll(in.get(succ));
                    }
                }

                Set<String> newIn = new HashSet<>(use.getOrDefault(inst, Collections.emptySet()));
                Set<String> outMinusDef = new HashSet<>(newOut);
                outMinusDef.removeAll(def.getOrDefault(inst, Collections.emptySet()));
                newIn.addAll(outMinusDef);

                if (!newIn.equals(in.get(inst)) || !newOut.equals(out.get(inst))) {
                    changed = true;
                    in.put(inst, newIn);
                    out.put(inst, newOut);
                }
            }
        }

        return new Map[]{in, out};
    }

    private Map<String, Set<String>> buildInterferenceGraph(List<Instruction> instructions, Map<Instruction, Set<String>> def, Map<Instruction, Set<String>> in, Map<Instruction, Set<String>> out) {

        Map<String, Set<String>> interferenceGraph = new HashMap<>();
        
        for (Set<String> set : in.values()) {
            set.forEach(v -> {
                if (!isTemporary(v)) {
                    interferenceGraph.putIfAbsent(v, new HashSet<>());
                }
            });
        }
        for (Set<String> set : out.values()) {
            set.forEach(v -> {
                if (!isTemporary(v)) {
                    interferenceGraph.putIfAbsent(v, new HashSet<>());
                }
            });
        }
        for (Set<String> set : def.values()) {
            set.forEach(v -> {
                if (!isTemporary(v)) {
                    interferenceGraph.putIfAbsent(v, new HashSet<>());
                }
            });
        }

        for (Instruction inst : instructions) {
            Set<String> currentDef = def.getOrDefault(inst, Collections.emptySet());
            Set<String> currentOut = out.getOrDefault(inst, Collections.emptySet());

            for (String d : currentDef) {
                if (isTemporary(d)) continue;

                for (String l : currentOut) {
                    if (isTemporary(l) || d.equals(l)) continue;

                    interferenceGraph.get(d).add(l);
                    interferenceGraph.get(l).add(d);
                }
            }

            if (currentDef.size() > 1) {
                List<String> defVars = new ArrayList<>(currentDef);
                for (int i = 0; i < defVars.size(); i++) {
                    for (int j = i + 1; j < defVars.size(); j++) {
                        interferenceGraph.get(defVars.get(i)).add(defVars.get(j));
                        interferenceGraph.get(defVars.get(j)).add(defVars.get(i));
                    }
                }
            }
        }

        return interferenceGraph;
    }

    private boolean colorGraph(Method method, Map<String, Set<String>> interferenceGraph, int maxRegisters, List<Report> reports) {
        Map<String, Integer> colorMap = new HashMap<>();
        Set<Integer> fixedColors = new HashSet<>();

        // Parameters and this
        // These are fixed and cannot be changed
        for (var entry : method.getVarTable().entrySet()) {
            String varName = entry.getKey();
            var descriptor = entry.getValue();

            if (descriptor.getScope() == VarScope.PARAMETER || varName.equals("this")) {
                colorMap.put(varName, descriptor.getVirtualReg());
                fixedColors.add(descriptor.getVirtualReg());
            }
        }

        // Local variables need coloring
        List<String> localsToColor = new ArrayList<>();
        for (String varName : method.getVarTable().keySet()) {
            if (!colorMap.containsKey(varName)) {
                localsToColor.add(varName);
            }
        }

        // Sort by number of interferences
        localsToColor.sort((v1, v2) -> {
            int deg1 = interferenceGraph.getOrDefault(v1, Collections.emptySet()).size();
            int deg2 = interferenceGraph.getOrDefault(v2, Collections.emptySet()).size();
            return Integer.compare(deg2, deg1);
        });

        for (String var : localsToColor) {
            Set<Integer> interferingColors = new HashSet<>(fixedColors);

            // Find colors of neighbors
            for (String neighbor : interferenceGraph.getOrDefault(var, Collections.emptySet())) {
                if (colorMap.containsKey(neighbor)) {
                    interferingColors.add(colorMap.get(neighbor));
                }
            }

            // Find lowest available color
            int color = 0;
            while (interferingColors.contains(color)) {
                color++;
            }
            colorMap.put(var, color);
        }

        if (maxRegisters > 0) {

            int highestReg = colorMap.values().stream().max(Integer::compareTo).orElse(0);
            int requiredRegisters = highestReg+1;

            if (requiredRegisters > maxRegisters) {
                reports.add(new Report(ReportType.ERROR, Stage.LLIR_OPTIMIZATION, -1, -1,
                        "Method " + method.getMethodName() + " requires " + requiredRegisters + " registers, but the limit (-r=" + maxRegisters + ") was exceeded."));
                return false;
            }
        }

        for (String var : localsToColor) {
            method.getVarTable().get(var).setVirtualReg(colorMap.get(var));
        }

        return true;
    }

}
