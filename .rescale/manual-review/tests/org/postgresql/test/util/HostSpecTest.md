# test/util/HostSpecTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`HostSpecTests` class)
Verdict: OK
Coverage: original 10 test cases + 1 @AfterEach, port 10 test cases + afterEach override; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@AfterEach void cleanup()` → munit `override def afterEach(context: AfterEach)`: structurally equivalent teardown.
- `assertTrue(x)` / `assertFalse(x)` → `assert(x)` / `assert(!x)`: semantically identical.
- `assertNull(x)` → `assert(x == null)`: semantically identical.
- `assertEquals(expected, actual)` (JUnit5 order) → `assertEquals(obtained, expected)` (munit order): standard framework difference, test semantics unchanged.
- Multi-file consolidation: six pgjdbc test classes merged into one `.scala` file; `HostSpecTests` is clearly delimited by its comment header and class boundary.
