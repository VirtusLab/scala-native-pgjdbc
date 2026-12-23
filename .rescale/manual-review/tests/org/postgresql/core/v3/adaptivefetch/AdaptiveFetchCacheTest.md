# core/v3/adaptivefetch/AdaptiveFetchCacheTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/core/v3/adaptivefetch/AdaptiveFetchCacheTests.scala
Verdict: OK
Coverage: original 37 test cases, port 37; missing: none

## Findings
None.

## Accepted adaptations
- Reflection-based private field access (`java.lang.reflect.Field`) replaced by platform-specific `AdaptiveFetchCacheTestAccess`; marked by class-level comment explaining Scala Native has no reflection. JVM platform presumably re-implements with reflection; Native uses direct access.
- JUnit 5 (`@BeforeEach` / `@Test`) replaced by munit `FunSuite` + `FunFixture`; constructor tests that create their own instance use plain `test(...)`, while tests that need the shared default instance use `cache.test(...)`. Semantics are identical.
- Assertion style: JUnit `assertEquals(expected, actual)` becomes munit `assertEquals(obtained, expected)` (argument order inverted per framework convention); `assertNull`/`assertNotNull`/`assertFalse` become `assert(x == null)` / `assert(x != null)` / `assert(!x)`.
- `setMaximumBufferVariable` defined but never called in either version; Scala port retains it with the comment "Unused in pgjdbc's test as well; kept for completeness."
