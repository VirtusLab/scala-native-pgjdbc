# test/ssl/PEMKeyManagerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PEMKeyManagerTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] `override val munitTimeout = scala.concurrent.duration.Duration(30, "s")` (line 34): The port adds a 30-second per-test timeout that has no equivalent in the original JUnit suite. Under normal conditions this will not trigger, but it is an unmarked behavioral constraint — if a test ever exceeds 30 s (e.g. a slow SSL handshake in CI) it will fail in the port where the original would still pass. Impact: low in practice, but introduces a spurious-failure risk not present in the original. Marked: no.

## Accepted adaptations
- `X500Principal[]` widened to `Array[java.security.Principal]` in `TestChooseClientAlias`: Scala arrays are invariant, so the original `Array[X500Principal]` would not compile where `Array[Principal]` is expected; widening to `Array[Principal]` is the correct Scala idiom.
- `try (Connection conn = …)` → `val conn = …; try { … } finally { conn.close() }`: standard Scala replacement for Java try-with-resources.
- `assertNotNull`/`assertNull` from JUnit replaced by private helpers delegating to munit `assert`: functionally equivalent.
- `PEMKeyManagerTest.class.getName()` → `classOf[PEMKeyManagerTests].getName`: standard Scala reflection idiom.
- `@BeforeEach`/`@AfterEach` → `override def beforeEach`/`override def afterEach`: munit lifecycle equivalent of JUnit 5 annotations.
