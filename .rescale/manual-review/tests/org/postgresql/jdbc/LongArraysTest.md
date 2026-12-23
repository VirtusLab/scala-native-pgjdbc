# test/java/org/postgresql/jdbc/LongArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/LongArraysTests.scala
Verdict: OK
Coverage: original 1 class (constructor only, delegates to AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Static field `longs` moved to companion object `LongArraysTests.data` — standard Scala idiom for Java statics.
- Class name `LongArraysTest` → `LongArraysTests` — consistent with project naming convention.
- Type parameter `long[]` → `Array[Long]` — correct Scala Native equivalent.
