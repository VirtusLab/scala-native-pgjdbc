# org/postgresql/jdbc/DoubleArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/DoubleArraysTests.scala
Verdict: OK
Coverage: original 1 class (0 test methods — all logic in AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Companion object used to hold `data` (replaces Java `static final` field) — standard Scala idiom, semantically identical.
