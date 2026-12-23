# test/jdbc2/DatabaseMetaDataTransactionIsolationTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseMetaDataTransactionIsolationTests.scala
Verdict: S2
Coverage: original 5 methods (14 test cases), port 5 methods (14 test cases); missing: none

## Findings

- [S2] `beforeEach` (Scala) vs `@BeforeEach resetTransactionIsolation` (Java): The Java `@BeforeEach` calls
  `con.setAutoCommit(true)` on the shared class-level connection and then runs ALTER DATABASE on that same
  connection. The Scala `beforeEach` instead opens a **new** `openPrivilegedDB()` connection, runs ALTER DATABASE
  on it, and never touches the shared `conn` connection. Two unmarked divergences: (a) the shared connection's
  `autoCommit` state is not reset between tests—if a test fails while `autoCommit=false`, subsequent `conn.test`
  cases may start with a dirty connection; (b) `openPrivilegedDB()` is used without a comment explaining the
  privilege requirement. Impact: test isolation risk on failure paths. Marked: no.

- [S2] `alterDatabaseDefaultTransactionIsolation` (lines 72–96) uses `openPrivilegedDB()` for the ALTER DATABASE
  command, while the Java original uses the shared `con` opened with `TestUtil.openDB()`. An extra finally-block
  restores the default within the test body (in addition to `beforeEach`), which is defensive but diverges from
  the original structure without a comment. Marked: no.

## Accepted adaptations

- `assertEquals` argument order swapped from JUnit5 convention (`expected, actual`) to MUnit convention
  (`obtained, expected`) in `assertIsolationEquals`—semantically equivalent, correct framework adaptation.
- `Supplier<String> message` replaced by plain `String message`—MUnit's `assertEquals` third arg accepts any
  value; lazy evaluation not needed in a test-only context.
- `@ParameterizedTest` / `@ValueSource` replaced by `for` loop over `List(...)` with individual `test(...)` or
  `conn.test(...)` registrations—idiomatic munit equivalent, all four values covered.
- `@BeforeAll` / `@AfterAll` static connection lifecycle replaced by `BaseTest` / `conn.test` fixture—expected
  structural adaptation for munit.
