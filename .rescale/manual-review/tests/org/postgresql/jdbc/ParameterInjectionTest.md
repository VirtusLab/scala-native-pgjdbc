# jdbc/ParameterInjectionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ParameterInjectionTests.scala
Verdict: OK
Coverage: original 6 test cases, port 6; missing: none

## Findings
None.

## Accepted adaptations
- `try-with-resources` for Connection and ResultSet replaced with explicit `try/finally` blocks — standard Scala Native adaptation (no ARM syntax).
- `interface ParameterBinder` replaced with `trait ParameterBinder` — idiomatic Scala equivalent.
- JUnit5 `assertEquals(expected, actual, message)` argument order correctly reversed to munit `assertEquals(obtained, expected, clue)` in all calls.
- `assertTrue(x)` replaced with `assert(x)` — functionally equivalent.
- `throws SQLException` declaration on helper method dropped — Scala has no checked exceptions; exceptions still propagate to munit which reports them as failures.
