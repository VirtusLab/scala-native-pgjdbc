# org/postgresql/jdbc/BitFieldTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/BitFieldTests.scala
Verdict: S2
Coverage: original 2 test methods, port 2; missing: none

## Findings
- [S2] Scala setUp fixture adds `stmt.close()` after the insert loop; the Java `setUp` never closes that `Statement`. No observable behavior change (the connection teardown would release it anyway), but the divergence is not marked with a comment explaining it was an intentional fix.

## Accepted adaptations
- `BaseTest4` / JUnit `setUp`+`tearDown` replaced by `munit.FunFixture[Connection]`; the port's scaladoc comment explicitly notes that BaseTest4 opened a first connection and setUp opened a second one, and that one connection per test is sufficient here — marked.
- `assertEquals(expected, actual, msg)` (JUnit 5 argument order) flipped to `assertEquals(obtained, expected, msg)` (munit argument order) throughout `checkBitFieldValue`; semantics identical, only failure-message labelling differs — standard idiom adaptation.
- Stale comment "Start from 1 to skip the first testBit value" in `TestGetObjectForBitFields` is a pre-existing inaccuracy carried over faithfully from the original (the loop iterates all entries in both versions).
