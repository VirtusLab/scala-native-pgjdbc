# org/postgresql/jdbc/ShortArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ShortArraysTests.scala
Verdict: OK
Coverage: original 0 test methods (all inherited from AbstractArraysTest), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Static field `shorts` moved to companion object `ShortArraysTests.data` — standard Scala idiom, no behavioral difference.
- `short[][][]` mapped to `Array[Array[Array[Short]]]` — Scala equivalent of the Java primitive array type.
- Constructor call expressed as primary constructor arguments in class definition — idiomatic Scala 3.
