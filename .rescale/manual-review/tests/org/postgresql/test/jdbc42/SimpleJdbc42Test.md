# test/jdbc42/SimpleJdbc42Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SimpleJdbc42Tests.scala
Verdict: OK
Coverage: original 1 test cases, port 1; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@Test` + `BaseTest4` replaced with munit `conn.test` + `BaseTest`: expected JVM→Native structural change.
- `assertTrue(...)` replaced with `assert(...)`: equivalent assertion under munit.
