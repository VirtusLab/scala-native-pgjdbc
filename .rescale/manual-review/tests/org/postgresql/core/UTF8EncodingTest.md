# test/java/org/postgresql/core/UTF8EncodingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EncodingTests.scala (class UTF8EncodingTests)
Verdict: OK
Coverage: original 1 parameterized test method (~160+ cases from data()), port same ~160+ cases via testStrings + for-loop registration; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@ParameterizedTest` + `@MethodSource("data")` → munit `for (str, idx) <- testStrings.zipWithIndex do test(label) { ... }`: standard JUnit→munit structural change; every generated case is preserved.
- Java `for`-loops with `i += STEP` rewritten as Scala `while` loops: logic identical.
- `java.lang.StringBuilder` and `scala.collection.mutable.StringBuilder` both expose `capacity`/`delete` with the same semantics (Scala's type delegates to Java's); `reallyLongString.capacity - 1` is equivalent to `reallyLongString.capacity() - 1`.
- Test label format changed from `"string={2}, encoding={0}"` to `"string #N (len chars)"` / `"string #N: prefix"`: cosmetic, no effect on test semantics.
