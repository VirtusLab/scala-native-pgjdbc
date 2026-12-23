# org/postgresql/jdbc/FloatObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/FloatObjectArraysTests.scala
Verdict: OK
Coverage: original 1 class (no test methods; tests inherited from AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- `java.lang.Float` aliased as `JFloat` instead of `Float[]`: Scala's `scala.Float` is a primitive (AnyVal) and cannot hold `null`; using the boxed `java.lang.Float` is required to represent the `null` element present in the original data array. This is a standard JVM->Scala Native adaptation and needs no further justification.
- Test data moved to a companion object: idiomatic Scala; semantically equivalent to a Java `static final` field.
