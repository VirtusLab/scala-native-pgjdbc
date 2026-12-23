# test/jdbc2/ConnectTimeoutTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ConnectTimeoutTests.scala
Verdict: S2
Coverage: original 1 test case (`timeout`), port 1 test case (`timeout`); missing: none

## Findings
- [S2] `@BeforeEach setUp() { TestUtil.initDriver() }` vs inline `Class.forName("org.postgresql.Driver")`: The original `setUp` calls `TestUtil.initDriver()`, which loads system properties from `build.properties` (host, port, dbname, user, password) but does NOT explicitly load the driver class (pgjdbc uses the JDBC ServiceLoader SPI for registration). The port replaces this with `Class.forName("org.postgresql.Driver")`, which forcibly loads the driver class but skips any property setup that `initDriver()` performs. No comment explains the divergence. Impact: for this specific test the credentials passed in `Properties` are irrelevant (the host is unreachable, so no handshake occurs), so there is no observable difference in the timeout scenario; however the missing property-loading step is undocumented and could matter if `TestUtil.getUser()` / `TestUtil.getPassword()` rely on system properties pre-loaded by `initDriver()`. Marked: no.

## Accepted adaptations
- `assumeFalse(e.getCause() instanceof NoRouteToHostException && interval < connectTimeoutMillis, ...)` → pattern match branch with `assume(false, ...)`: semantically equivalent (skips the test only when cause is NoRouteToHostException and interval is below threshold).
- `fail("SQLException expected")` moved inside the `try` block (after `getConnection`): functionally equivalent — if `getConnection` returns without throwing, `fail` is reached; if it throws `SQLException`, the `catch` branch runs instead.
- `override val munitTimeout = Duration(30, "s")` added: reasonable guard for Scala Native test execution; does not affect JDBC connect-timeout logic under test.
- `static final` constants → `private val`: idiomatic Scala, no semantic change.
