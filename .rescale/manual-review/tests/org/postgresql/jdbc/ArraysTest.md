# org/postgresql/jdbc/ArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ArraysTests.scala
Verdict: OK
Coverage: original 3 test cases, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `assertThrows(PSQLException.class, () -> {...})` → `intercept[PSQLException] {...}`: idiomatic munit equivalent, same semantics.
- `assertFalse(support.supportBinaryRepresentation(...))` → `assert(!support.supportBinaryRepresentation(...))`: logically identical.
- `new BigDecimal[]{}` / `new BigDecimal[]{BigDecimal.valueOf(3)}` → `new Array[BigDecimal](0)` / `Array(BigDecimal.valueOf(3))`: Scala array literal equivalents.
