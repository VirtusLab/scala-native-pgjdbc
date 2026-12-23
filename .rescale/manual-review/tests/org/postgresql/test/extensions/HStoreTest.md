# test/extensions/HStoreTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/HStoreTests.scala
Verdict: OK
Coverage: original 5 test cases, port 5; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `setUp()`/`@Test` lifecycle → munit `FunFixture[Connection]` with per-test setup/teardown; connection opened and closed per test, with an explicit `catch` block to close the connection when an `assume` or other pre-condition throws — a correct improvement over the original's implicit JUnit teardown.
- `assumeTrue(isHStoreEnabled(con), msg)` → `assume(isHStoreEnabled(con), msg)` and `assumeFalse(preferQueryMode == PreferQueryMode.SIMPLE, msg)` → `assume(preferQueryMode != PreferQueryMode.SIMPLE, msg)` — semantically identical.
- `assumeMinimumServerVersion(msg, ServerVersion.v8_3)` → `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3), msg)` — equivalent; version check logic moved to helper.
- `assertEquals(expected, actual)` (JUnit) → `assertEquals(obtained, expected)` (munit) argument-order swap throughout — standard JUnit→munit adaptation.
- `Collections.singletonMap("a", 1)` (Java autoboxes `int` to `Integer`) → `Collections.singletonMap("a", Integer.valueOf(1))` — identical at runtime.
