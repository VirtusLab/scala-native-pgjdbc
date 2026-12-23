# org/postgresql/jdbc/LongObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/LongObjectArraysTests.scala
Verdict: OK
Coverage: original 0 test cases (all inherited from AbstractArraysTest), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Static `Long[][][]` field moved to a companion object — standard Scala equivalent of Java `static`, no behavioral difference.
