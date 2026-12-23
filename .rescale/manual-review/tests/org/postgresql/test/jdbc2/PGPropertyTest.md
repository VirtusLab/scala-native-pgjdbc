# test/jdbc2/PGPropertyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGPropertyTests.scala
Verdict: S2
Coverage: original 11 test cases, port 11; missing: none

## Findings
- [S2] `isPresentWithParseURLResult` (Scala line 171-173) vs Java line 203: Scala introduces `val sep = if TestUtil.getURL().contains("?") then "&" else "?"` and uses `sep` to append `ssl=true` to the URL, while the original hardcodes `"&ssl=true"`. This is an unmarked divergence. If `TestUtil.getURL()` returns a URL without an existing query string the Java version would produce a malformed URL and likely fail to parse; the Scala version would correctly use `?`. In practice `TestUtil.getURL()` always includes query parameters so the behavior is equivalent, but the divergence is not explained by a comment. Impact: no observable behavior change in the current test environment. Marked: no

## Accepted adaptations
- `dataSourceProperties`: `java.beans.Introspector` is unavailable on Scala Native; replaced by `PlatformTestAccess.beanProperties[PGSimpleDataSource]` and a `BeanProperty` abstraction that maps to compile-time macro on Native / Introspector on JVM. Comment present.
- `isPresentWithParseURLResult`: `System.setProperties()` is unavailable in Scala Native's javalib; replaced by `PlatformTestAccess.setSystemProperties(sysProperties)`. Comment present.
- JUnit 5 (`@BeforeEach`/`@AfterEach`/`@Test`) converted to munit (`beforeEach`/`afterEach`/`test(...){}`). Expected structural change.
- `overWriteDSProperties`: `assertSame(AutoSave.CONSERVATIVE, ...)` replaced by `assert(... eq AutoSave.CONSERVATIVE)` — reference equality preserved via Scala `eq`. Semantically identical.
- `assertEquals` argument order: munit's `assertEquals(obtained, expected)` vs JUnit 5's `assertEquals(expected, actual)` — arguments consistently reordered throughout; equality checks are symmetric so no semantic change.
