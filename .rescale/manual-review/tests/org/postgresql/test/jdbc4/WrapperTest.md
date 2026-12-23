# test/jdbc4/WrapperTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/WrapperTests.scala
Verdict: S2
Coverage: original 13 test cases, port 13; missing: none

## Findings
- [S2] `connectionUnwrapPGDataSource` (port line 87-102) vs Java lines 90-101: port wraps assertions in `try/finally { connection.close() }`, closing the extra data-source connection. The original leaks it. No assertion is weakened or removed, but the behavior diverges (resource cleanup now happens). Unmarked. Impact: test-isolation improvement only; no assertion affected. Marked: no
- [S2] `connectionUnwrapConnection` failure message: original says "connection.unwrap(PGConnection.class) should return PGConnection instance" (copy-paste error — the test actually unwraps `Connection.class`). Port corrects the message to "connection.unwrap(Connection.class) should return Connection instance". Unmarked change; affects only the text emitted on failure, not the assertion itself. Marked: no

## Accepted adaptations
- JUnit 5 `@BeforeEach`/`@AfterEach` replaced by munit `FunFixture` — idiomatic and structurally equivalent.
- `assertFalse`/`assertTrue`/`assertNotNull` replaced by munit `assert`/`assertNotEquals` — equivalent semantics.
- Java `private interface PrivateInterface` replaced by Scala `private trait PrivateInterface` — compiles to a Java interface under both JVM and Scala Native; `isWrapperFor` behaviour is identical.
- `classOf[T]` used in place of `T.class` — standard Scala equivalent.
