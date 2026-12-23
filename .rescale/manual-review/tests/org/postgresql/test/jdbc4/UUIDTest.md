# test/jdbc4/UUIDTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UUIDTests.scala
Verdict: S2
Coverage: original 2 test cases (testUUID, testUUIDString), port 2; missing: none

## Findings
- [S2] No `assumeMinimumServerVersion(ServerVersion.v8_3)` in fixture setup vs Java `setUp()` calling it before each test: the original guards the entire test class against PostgreSQL < 8.3; the port runs unconditionally. Impact: on a pre-8.3 server the tests fail with an unexpected SQL error rather than being skipped. Benign against any supported server today, but the divergence is unmarked.

## Accepted adaptations
- JUnit5 `@ParameterizedClass` / `@MethodSource` → munit `FunFixture` looped over `allParams`: structural equivalence, all BinaryMode × StringType combinations are exercised.
- `preferQueryMode` base-class field → `getPreferQueryMode(con)` using `con.unwrap(PGConnection).getPreferQueryMode()`: dynamically reads the same value from the live connection rather than from a cached field; functionally equivalent.
- `assertEquals(expected, actual)` (JUnit) → `assertEquals(obtained, expected)` (munit convention): argument order flipped per munit idiom; pass/fail logic is identical, only failure message differs.
- `StringType` enum defined locally in the port instead of inheriting from `BaseTest4`: values match (`UNSPECIFIED`, `VARCHAR`).
