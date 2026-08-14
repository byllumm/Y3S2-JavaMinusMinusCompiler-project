# Compiler Project

## Students

| Student Number | Name            |
|----------------|-----------------|
|up202304836     | Guilherme Santos |
|up202305009     | José Vizcaíno   |
|up202306990     | Matilde Fonseca |
|up202303855     | Rafael Rodrigues |

## Self-Evaluation

**19/20**

## Extensions Developed

### Declarations

* Arbitrary Position - Completely implemented
* Method Visibility - Completely implemented
* Field Initializer - Completely implemented

### Statements

* `if` without `else` - Completely implemented
* `for` Loop Statement - Completely implemented
* `do-while` Loop Statement - Completely implemented

### Entities and Operations

* Additional Arithmetic Operations - Completely implemented
* Additional Logical Operations - Completely implemented

### Calls

* Local `static` Methods - Completely implemented
* `new` with Arguments - Completely implemented
* Implicit `this` - Completely implemented

### Arrays

* Array Initializer - Completely implemented
* Multidimensional Arrays - Completely implemented
* Array Semantics - Completely implemented

### Optimizations

* Constant Propagation and Folding - Completely implemented
* Branch Elimination - Completely implemented
* Dead Code Elimination - Completely implemented

# Repository Structure

The base repository has several folders, the main ones are:

- `src`: The source folder for the project.
- `test`: Folder for our own tests.
- `test-public`: Public tests, similar to the majority of the private tests that will be used for evaluation. This folder was modified by automatic updates during the semester.


The remaining folders are:

- `libs`: Libraries in JAR format, required for the project.
- `libs-jmm`: Java code that can be imported in our Java-- classes. Contains a `java` folder, with the source code, and a `compiled` folder with the same classes, in compiled format. The build system automatically compiles the files inside the `java` folder and stores them in the `compiled` folder.

