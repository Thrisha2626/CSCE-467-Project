/**
 * CHALLENGE 2 — Call Graph Limitation (Dynamic Dispatch / Polymorphism)
 *
 * This program builds a Call Graph successfully using SootUp's
 * Class Hierarchy Analysis (CHA). It WORKS — but what it produces
 * reveals a fundamental limitation of static call graph analysis.
 *
 * =============================================================
 * YOUR TASKS:
 * =============================================================
 *   1. Compile and run this program as-is (no bugs to fix here).
 *   2. Look at the call edges printed for dispatch().
 *   3. Answer the discussion questions at the bottom of this file.
 *
 * =============================================================
 * TARGET CLASS — save as Polymorphic.java, compile with: javac Polymorphic.java
 * =============================================================
 *
 * public class Polymorphic {
 *
 *     public abstract static class Animal {
 *         public abstract void speak();
 *     }
 *
 *     public static class Dog extends Animal {
 *         public void speak() { System.out.println("Woof"); }
 *     }
 *
 *     public static class Cat extends Animal {
 *         public void speak() { System.out.println("Meow"); }
 *     }
 *
 *     public static class Snake extends Animal {
 *         public void speak() { System.out.println("Hiss"); }
 *     }
 *
 *     // At runtime, ONLY a Dog is EVER passed into this method.
 *     // But CHA cannot know that — it only looks at the type hierarchy.
 *     public static void dispatch(Animal a) {
 *         a.speak();    // <-- virtual call: which speak() will CHA report?
 *     }
 *
 *     public static void main(String[] args) {
 *         dispatch(new Dog());    // Only Dog is ever used
 *     }
 * }
 *
 * =============================================================
 * DEPENDENCIES (Maven pom.xml excerpt):
 * =============================================================
 *
 * <dependency>
 *     <groupId>org.sootup.java</groupId>
 *     <artifactId>sootup.java.bytecode</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 * <dependency>
 *     <groupId>org.sootup.java</groupId>
 *     <artifactId>sootup.java.core</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 * <dependency>
 *     <groupId>org.sootup</groupId>
 *     <artifactId>sootup.callgraph</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 *
 * =============================================================
 * HOW TO RUN:
 *   javac Polymorphic.java
 *   javac -cp .:sootup-deps.jar CallGraphLimit.java
 *   java  -cp .:sootup-deps.jar CallGraphLimit
 * =============================================================
 */

import sootup.callgraph.CallGraph;
import sootup.callgraph.ClassHierarchyAnalysisAlgorithm;
import sootup.core.signatures.MethodSignature;
import sootup.core.types.ClassType;
import sootup.java.bytecode.inputlocation.JavaClassPathAnalysisInputLocation;
import sootup.java.core.JavaIdentifierFactory;
import sootup.java.core.views.JavaView;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class CallGraphLimit {

    public static void main(String[] args) {

        // -------------------------------------------------------
        // STEP 1: Load the bytecode
        // -------------------------------------------------------
        JavaClassPathAnalysisInputLocation inputLocation =
                new JavaClassPathAnalysisInputLocation(".");

        JavaView view = new JavaView(List.of(inputLocation));

        JavaIdentifierFactory factory = JavaIdentifierFactory.getInstance();

        // -------------------------------------------------------
        // STEP 2: Define the entry point — main()
        // -------------------------------------------------------
        ClassType classType = factory.getClassType("Polymorphic");

        MethodSignature mainSig = factory.getMethodSignature(
                classType,
                "main",
                "void",
                List.of("java.lang.String[]")
        );

        // -------------------------------------------------------
        // STEP 3: Build the call graph using CHA
        //
        // CHA = Class Hierarchy Analysis
        //   - Looks at the declared type of a variable (e.g., Animal)
        //   - Adds an edge to EVERY method that COULD be called based
        //     on the type hierarchy — regardless of what is actually
        //     instantiated at runtime.
        //   - Fast and sound (never misses a real edge)
        //   - But imprecise (adds many edges that never fire at runtime)
        // -------------------------------------------------------
        ClassHierarchyAnalysisAlgorithm cha =
                new ClassHierarchyAnalysisAlgorithm(view);

        CallGraph callGraph = cha.initialize(List.of(mainSig));

        // -------------------------------------------------------
        // STEP 4: Inspect edges out of dispatch()
        // -------------------------------------------------------
        MethodSignature dispatchSig = factory.getMethodSignature(
                classType,
                "dispatch",
                "void",
                List.of("Polymorphic$Animal")   // inner class naming convention
        );

        Set<MethodSignature> targets = callGraph.callsFrom(dispatchSig)
                .collect(Collectors.toSet());

        System.out.println("============================================================");
        System.out.println(" Call Graph edges OUT of dispatch(Animal a)");
        System.out.println("============================================================");
        System.out.println();

        if (targets.isEmpty()) {
            System.out.println("  [!] No edges found — check that Polymorphic.class is");
            System.out.println("      on the classpath and the signature matches.");
        } else {
            for (MethodSignature target : targets) {
                System.out.println("  dispatch()  -->  " + target);
            }
        }

        System.out.println();
        System.out.println("  CHA reported " + targets.size() + " possible target(s) for a.speak()");
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" What ACTUALLY happens at runtime:");
        System.out.println("============================================================");
        System.out.println();
        System.out.println("  dispatch() is only ever called with a Dog instance.");
        System.out.println("  So at runtime, ONLY Dog.speak() is ever executed.");
        System.out.println("  That is 1 real target out of " + targets.size() + " that CHA reported.");
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" WHY does this happen?");
        System.out.println("============================================================");
        System.out.println();
        System.out.println("  CHA only looks at the declared type of `a`, which is Animal.");
        System.out.println("  It then finds every subclass of Animal that implements speak():");
        System.out.println("    -> Dog, Cat, Snake");
        System.out.println("  It adds an edge to ALL of them — this is a safe over-approximation.");
        System.out.println("  CHA does NOT track which objects are actually created (new Dog()).");
        System.out.println("  That would require points-to analysis, which CHA does not do.");
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" DISCUSSION QUESTIONS");
        System.out.println("============================================================");
        System.out.println();
        System.out.println("  Q1. What does it mean for a call graph to be 'sound'?");
        System.out.println("      Is CHA's output here sound? Why or why not?");
        System.out.println();
        System.out.println("  Q2. What does it mean for a call graph to be 'precise'?");
        System.out.println("      Is CHA's output here precise? Why or why not?");
        System.out.println();
        System.out.println("  Q3. Why is imprecision a problem for real-world analysis tools");
        System.out.println("      (e.g., bug detectors, security scanners, optimizers)?");
        System.out.println();
        System.out.println("  Q4. What more advanced algorithm could reduce the number of");
        System.out.println("      spurious edges here? What additional information does it use?");
        System.out.println("      (Hint: think about which objects are actually allocated.)");
        System.out.println();
        System.out.println("  BONUS: Add a second call site in main():");
        System.out.println("           dispatch(new Cat());");
        System.out.println("         Rerun the analysis. Does the call graph change?");
        System.out.println("         Should it? What does this tell you about CHA?");
    }
}