# test/jdbc2/UpdateableResultTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UpdateableResultTests.scala
Verdict: OK
Coverage: original 29 test cases, port 29; missing: none

## Findings
None.

## Accepted adaptations
- JUnit @BeforeEach/AfterEach lifecycle (via BaseTest4.setUp/tearDown) → munit FunFixture[Connection]: each test gets its own fresh connection and schema setup/teardown, which is semantically equivalent (JUnit 5 also runs setUp/tearDown per test method).
- Scala setup adds defensive `dropTable` calls before creating tables to handle leftover state across runs; teardown additionally drops `multicol` which the original omits. Both are improvements in hygiene, not logic changes.
- JUnit `assertEquals(expected, actual)` argument order → munit `assertEquals(actual, expected)` throughout; affects only failure messages, not correctness.
- try-catch with `fail()` → `intercept[SQLException]` throughout `checkPositioning` and inline in several tests; equivalent behavior.
- `assertNull(x)` → `assert(x == null)`; equivalent.
- `assertArrayEquals(bytes, rs.getBytes(4))` → `assert(java.util.Arrays.equals(bytes, rs.getBytes(4)))`; equivalent.
- `private static void checkPositioning` → `private def checkPositioning`: Scala lacks static methods on classes; instance method is correct.
- `val st2` rename in `testDeleteRows` to avoid reassigning a `val`; both statements are closed correctly.
- `assumeTrue` (JUnit Jupiter) → `assume` (munit): equivalent skip semantics.
- `assert(rs != null)` replaces `assertNotNull(rs)`: equivalent.
