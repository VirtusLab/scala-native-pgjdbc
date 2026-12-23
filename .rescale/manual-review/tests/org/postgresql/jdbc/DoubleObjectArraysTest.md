# test/java/org/postgresql/jdbc/DoubleObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/DoubleObjectArraysTests.scala
Verdict: OK
Coverage: original 1 class (fixture only, all tests in AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Data moved to companion object; `java.lang.Double` imported as `JDouble` and used as explicit element type to allow `null` in Scala arrays — equivalent to Java's `Double[]` boxed type.
