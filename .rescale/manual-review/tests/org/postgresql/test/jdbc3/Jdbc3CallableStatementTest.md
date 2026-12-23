# test/jdbc3/Jdbc3CallableStatementTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/Jdbc3CallableStatementTests.scala
Verdict: S2
Coverage: original 34 test cases, port 34; missing: none

## Findings

- [S2] `getBit2WithoutArg` Scala line 439-440 vs Java lines 423-425: Java has `assertTrue(call.getBoolean(1))` immediately before `fail(...)` inside the try block that expects a SQLException to have been thrown. The port replaces this with a bare `call.getBoolean(1)` discarding the boolean result. The `assertTrue` was effectively dead code (the exception from `call.execute()` or `call.getBoolean(1)` is expected to skip it; if not thrown, `fail` still fires), so there is no observable behavior difference. Unmarked divergence. Impact: none in practice. Marked: no

## Accepted adaptations

- JUnit 5 `setUp`/`tearDown` with a shared `con` field replaced by munit `FunFixture[Connection]`; each test gets its own connection and schema objects — equivalent isolation model.
- `assumeNotSimpleQueryMode()` from `BaseTest4` replaced by an inline `con.unwrap(...).getPreferQueryMode()` check with `assume` — equivalent skip semantics.
- `assumeMinimumServerVersion(ServerVersion.vN)` replaced by `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.vN))` — equivalent.
- `System.out.println(...)` inside `call5Times` loop removed (debug output, not an assertion).
- Unused intermediate variable `float x = val.floatValue()` in `testUpdateReal` dropped (dead code in the original).
- `Boolean.TRUE` / `Boolean.FALSE` spelled as `java.lang.Boolean.TRUE` / `java.lang.Boolean.FALSE` to avoid resolving to Scala's `Boolean` companion.
- JUnit `assertEquals(expected, actual)` argument order swapped to munit `assertEquals(obtained, expected)` throughout.
