package extensions.statements;

import org.junit.Test;
import org.specs.comp.ollir.ClassUnit;
import org.specs.comp.ollir.inst.CondBranchInstruction;
import org.specs.comp.ollir.inst.GotoInstruction;
import org.specs.comp.ollir.inst.ReturnInstruction;
import pt.up.fe.comp.test.env.OllirTestEnv;

import static org.junit.Assert.assertFalse;

public class StatementsExtensionsOllirTest extends OllirTestEnv {
    private static final String BASE_PATH = "extensions/statements/jmm/";
    private static final String RESOURCES_LOCATION = "test-public";

    public StatementsExtensionsOllirTest() {
        super(BASE_PATH, RESOURCES_LOCATION);
    }

    public ClassUnit toOllir(String resourceName) {
        var ollirResult = jmmToOllir(resourceName);
        var classUnit = ollirResult.getOllirClass();
        assertNotNull("Ollir class unit should not be null", classUnit);
        assertEquals("Class name not what was expected", resourceName.replace(".jmm", ""), classUnit.getClassName());
        return classUnit;
    }

    @Test
    public void testSimpleIfWithoutElse() {
        var classUnit = toOllir("IfSimpleNoElse.jmm");
        var method = classUnit.getMethods().stream()
                .filter(m -> m.getMethodName().equals("method"))
                .findFirst()
                .orElseThrow();

        // Should still generate a conditional branch
        assertInstExists(CondBranchInstruction.class, method);

        // And method should still return
        assertInstExists(ReturnInstruction.class, method);
    }

    @Test
    public void testIfWithoutElseEarlyReturn() {
        var classUnit = toOllir("IfNoElseEarlyReturn.jmm");
        var method = classUnit.getMethods().stream()
                .filter(m -> m.getMethodName().equals("method"))
                .findFirst()
                .orElseThrow();

        assertInstExists(CondBranchInstruction.class, method);
        assertInstExists(ReturnInstruction.class, method);
    }

    @Test
    public void testForSemanticsStrong() {
        var ollirResult = jmmToOllir("ForSimple.jmm");
        var ollirCode = ollirResult.getOllirCode();

        // Initialization must exist
        assertTrue("Missing initialization of i",
                ollirCode.contains("i.i32 :=.i32 0.i32"));

        // Update must exist
        assertTrue("Missing update of i",
                ollirCode.contains("i.i32 :=.i32"));

        assertTrue("Missing increment (i + 1)",
                ollirCode.contains("+.i32 1.i32"));

        // Body must exist
        assertTrue("Missing sum update",
                ollirCode.contains("sum.i32 :=.i32"));

        assertTrue("Missing sum + i",
                ollirCode.contains("sum.i32 +.i32 i.i32"));

        // Control flow
        assertTrue("Missing loop condition",
                ollirCode.contains("<.i32"));

        assertTrue("Missing conditional branch",
                ollirCode.contains("if"));

        assertTrue("Missing loop jump",
                ollirCode.contains("goto"));
    }

    @Test
    public void testForUpdateInsideLoop() {
        var ollirCode = jmmToOllir("ForSimple.jmm").getOllirCode();

        int updateIndex = ollirCode.indexOf("i.i32 :=.i32");
        int gotoIndex = ollirCode.lastIndexOf("goto");

        assertTrue("Update must happen before loop jump",
                updateIndex < gotoIndex);
    }

    @Test
    public void testForUpdateIsAssignmentNotExpression() {
        var ollirCode = jmmToOllir("ForSimple.jmm").getOllirCode();

        // This catches the buggy pattern: "i + 1" without assignment
        boolean hasUpdateAssignment = ollirCode.contains("i.i32 :=.i32")
                && ollirCode.contains("+.i32 1.i32");

        assertTrue("Update must assign back to i (i = i + 1)", hasUpdateAssignment);
    }

    @Test
    public void testNoUselessInitExpression() {
        var ollirCode = jmmToOllir("ForSimple.jmm").getOllirCode();

        // If init is missing, loop starts without i being set
        assertFalse("Found literal '0' without assignment (buggy init)",
                ollirCode.contains("0.i32;\n") && !ollirCode.contains("i.i32 :=.i32 0.i32"));
    }

    @Test
    public void testForActuallyUsesUpdatedValue() {
        var ollirCode = jmmToOllir("ForSimple.jmm").getOllirCode();

        int updatePos = ollirCode.indexOf("i.i32 :=.i32");
        int loopBackPos = ollirCode.lastIndexOf("goto");

        assertTrue("Update must happen before looping back",
                updatePos < loopBackPos);
    }

    @Test
    public void testForNeedsInit() {
        var ollirCode = jmmToOllir("ForNeedsInit.jmm").getOllirCode();

        assertTrue("Init assignment missing",
                ollirCode.contains("i.i32 :=.i32 5.i32"));
    }

    @Test
    public void testForNeedsUpdate() {
        var ollirCode = jmmToOllir("ForNeedsUpdate.jmm").getOllirCode();

        assertTrue("Missing increment",
                ollirCode.contains("+.i32 1.i32"));

        assertTrue("Missing assignment of increment back to i",
                ollirCode.contains("i.i32 :=.i32"));
    }

    @Test
    public void testForOrderMatters() {
        var ollirCode = jmmToOllir("ForOrderMatters.jmm").getOllirCode();

        int bodyPos = ollirCode.indexOf("res.i32 +.i32");
        int updatePos = ollirCode.indexOf("i.i32 :=.i32");

        assertTrue("Update must happen after body",
                updatePos > bodyPos);
    }

    @Test
    public void testIfNoElseKiller() {
        var classUnit = toOllir("IfNoElseEdge.jmm");

        var method = classUnit.getMethods().stream()
                .filter(m -> m.getMethodName().equals("method"))
                .findFirst()
                .orElseThrow();

        // Must have conditional branches
        assertInstExists(CondBranchInstruction.class, method);

        // Must still reach return
        assertInstExists(ReturnInstruction.class, method);
    }

    @Test
    public void testDoWhileRunsAtLeastOnce() {
        var classUnit = toOllir("DoWhileOnce.jmm");

        var method = classUnit.getMethods().stream()
                .filter(m -> m.getMethodName().equals("method"))
                .findFirst()
                .orElseThrow();

        assertInstExists(CondBranchInstruction.class, method);
        assertInstExists(GotoInstruction.class, method);
    }
}


