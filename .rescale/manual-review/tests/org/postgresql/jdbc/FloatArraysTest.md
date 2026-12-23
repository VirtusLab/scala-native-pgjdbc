# test/java/org/postgresql/jdbc/FloatArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/FloatArraysTests.scala
Verdict: OK
Coverage: original 1 constructor (data fixture only, delegates all tests to AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Data moved to companion object `FloatArraysTests` — idiomatic Scala, no semantic change.
- Java `float[][][]` literal initializer → Scala `Array[Array[Array[Float]]]` with explicit `Array[Float](...)` calls — equivalent representation, all 12 values match exactly.
