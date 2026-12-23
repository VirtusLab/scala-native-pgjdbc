# test/jdbc2/optional/BaseDataSourceTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BaseDataSourceTests.scala
Verdict: S2
Coverage: original 7 test methods, port 7; missing: none

## Findings

- [S2] `setupDataSource` (`public static` → `protected def`): The original is a public static utility callable from any class (e.g., `BaseDataSourceTest.setupDataSource(ds)`). The port makes it a protected instance method accessible only to subclasses. Any code that called it as a static class method would not compile. The divergence is not marked in this file (a comment in `XADataSourceTests.scala` notes the consequence and works around it by copying the body, but the base file itself has no comment). Impact: loss of public static accessibility; behaviorally equivalent within subclasses. Marked: no (in this file).

- [S2] `testNotPooledEnabled` guard added without comment: The port introduces a protected template method `testNotPooledEnabled: Boolean = true` and wraps `testNotPooledConnection` registration in `if testNotPooledEnabled then`. The original Java class always registers the test; subclasses that want different behavior *override the test method itself*. The Scala mechanism instead allows subclasses to silently skip the test entirely rather than replace it with a modified assertion. `PoolingDataSourceTests` already uses this to drop the test, whereas `PoolingDataSourceTest.java` overrides it with a pooling-specific assertion. No comment in `BaseDataSourceTests.scala` explains this structural change. Impact: in this base class the default is `true` (no behavior change), but the hook creates a path for subclasses to omit tests that the original required. Marked: no.

## Accepted adaptations

- JNDI round-trip (`InitialContext`/`MiniJndiContextFactory`) replaced by `PlatformTestAccess.jndiRebindAndLookup`: marked with an inline comment in `testJndi` and a detailed doc-comment in `PlatformTestAccess.scala`. Reproduces MiniJndiContext's Reference+ObjectFactory path; the Serializable/MarshalledObject fallback (never taken by the test) is documented as unsupported.
- `testUseConnection()` call in `testJndi` inlined with `// inline testUseConnection` comment; logic is verbatim.
- `setUp`/`tearDown` replaced by munit `FunFixture` (`dsFixture`) — standard munit lifecycle idiom.
- `assertNotSame`/`assertSame` expressed via `ne`/`eq` — idiomatic Scala reference-equality.
- `assertNotNull(bds, ...)` expressed as `assertNotEquals(bds, null, ...)` — equivalent.
- `stmt.close()` added at the end of fixture setup (statement left unclosed in original Java setUp) — an improvement, not a divergence.
