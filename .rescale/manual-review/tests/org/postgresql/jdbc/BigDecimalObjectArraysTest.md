# test/java/org/postgresql/jdbc/BigDecimalObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/BigDecimalObjectArraysTests.scala
Verdict: OK
Coverage: original 0 direct test methods (all inherited from AbstractArraysTest), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Static field `doubles` moved to companion object `BigDecimalObjectArraysTests.data` — idiomatic Scala, no behavioral difference.
- Double literal suffix changed from uppercase `D` to lowercase `d` — same semantics in both languages.
