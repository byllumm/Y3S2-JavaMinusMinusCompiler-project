package extensions.entitiesandops;

import org.junit.Test;
import org.specs.comp.ollir.ClassUnit;
import pt.up.fe.comp.test.env.OllirTestEnv;

import static org.junit.Assert.assertTrue;

public class EntitiesAndOpsExtensionsOllirTest extends OllirTestEnv {
    private static final String BASE_PATH = "extensions/entitiesandops/jmm/";
    private static final String RESOURCES_LOCATION = "test-public";

    public EntitiesAndOpsExtensionsOllirTest() {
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
    public void testPrefixIncrementMutatesVariable() {
        var ollirCode = jmmToOllir("PrefixIncrement.jmm").getOllirCode();

        // Must calculate i + 1
        assertTrue("Missing increment addition",
                ollirCode.contains("+.i32 1.i32"));

        // CRITICAL: Must assign the result back to 'i'
        assertTrue("Missing assignment back to the original variable for ++",
                ollirCode.contains("i.i32 :=.i32"));
    }

    @Test
    public void testPrefixDecrementMutatesVariable() {
        var ollirCode = jmmToOllir("PrefixDecrement.jmm").getOllirCode();

        // Must calculate i - 1
        assertTrue("Missing decrement subtraction",
                ollirCode.contains("-.i32 1.i32"));

        // CRITICAL: Must assign the result back to 'i'
        assertTrue("Missing assignment back to the original variable for --",
                ollirCode.contains("i.i32 :=.i32"));
    }

    @Test
    public void testUnaryMinus() {
        var ollirCode = jmmToOllir("UnaryMinus.jmm").getOllirCode();

        // Unary minus does not mutate the original variable, it just negates it
        assertTrue("Missing unary minus operation",
                ollirCode.contains("-.i32 i.i32") || ollirCode.contains("0.i32 -.i32 i.i32"));
    }

    @Test
    public void testLogicalOrShortCircuit() {
        var ollirCode = jmmToOllir("LogicalOr.jmm").getOllirCode();

        // Must contain an if-statement for the short-circuit evaluation
        assertTrue("Missing short-circuit condition check",
                ollirCode.contains("if ("));

        // Must contain a jump to skip the RHS
        assertTrue("Missing goto for short-circuit logic",
                ollirCode.contains("goto"));

        // Must have the hardcoded true value when LHS is true
        assertTrue("Missing true assignment (1.bool) for short-circuit",
                ollirCode.contains("1.bool"));
    }

    @Test
    public void testRelationalOperators() {
        var ollirCode = jmmToOllir("RelationalOps.jmm").getOllirCode();

        // Check that the relational operators are correctly typed (comparing .i32)
        assertTrue("Missing >= comparison", ollirCode.contains(">=.i32"));
        assertTrue("Missing <= comparison", ollirCode.contains("<=.i32"));
        assertTrue("Missing > comparison", ollirCode.contains(">.i32"));

        // Ensure the result of a comparison is stored in a boolean temporary
        assertTrue("Missing assignment to a boolean temp", ollirCode.contains(":=.bool"));
    }

    @Test
    public void testEqualityOperators() {
        var ollirCode = jmmToOllir("EqualityOps.jmm").getOllirCode();

        assertTrue("Missing == comparison", ollirCode.contains("==.i32"));
        assertTrue("Missing != comparison", ollirCode.contains("!=.i32"));
    }
}
