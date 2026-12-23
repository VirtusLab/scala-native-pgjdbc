# test/jdbc2/TimezoneTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TimezoneTests.scala
Verdict: S2
Coverage: original 16 test methods, port 41 test cases (9 direct + 26 from localTimestampsInNonDSTZones loop + 6 named-TZ variants); missing: none

## Findings

- [S2] `afterAll()` vs `@AfterEach tearDown()`: Java restores the JVM default timezone (`TimeZone.setDefault(saveTZ)`) after **each** test via `@AfterEach`. Scala restores it only in `afterAll()`, i.e. once after all tests in the suite. Within the suite, isolation is maintained because the fixture `setup` resets the timezone to GMT+01 before every test. However, any test suite that runs in the same JVM after a `localTimestamps*` test but before `afterAll()` completes may observe a modified default timezone. The change is unmarked. Impact: potential cross-suite timezone contamination; within-suite semantics are equivalent. Marked: no

- [S2] `localTimestamps` / `localTimestampsInNonDSTZones` timezone string format: Java uses `String.format("GMT%02d", i)` (e.g. "GMT01", "GMT13" for positive offsets; "GMT-1" for i=-1). Scala uses `f"GMT$i%+03d"` (e.g. "GMT+01", "GMT+13", "GMT-01"). The explicit `+` sign in the Scala format matches the standard `java.util.TimeZone` custom-ID syntax ("GMT+HH"). The Java format omits the sign for positive offsets ("GMT01"), which is non-standard; on a strict TZ parser this would silently fall back to UTC, making the original Java tests for positive-offset timezones effectively test UTC rather than the intended zone. The Scala format is more correct, but the change is unmarked and could produce observably different test coverage from the original. Impact: each of the 26 non-DST timezone sub-cases covers a different effective timezone than the Java original intended. Marked: no

- [S2] `PGProperty.PREPARE_THRESHOLD.set(p, 1)` → `props.setProperty("prepareThreshold", "1")`: The Scala fixture uses a raw string key instead of the type-safe `PGProperty` enum. Functionally equivalent at runtime, but bypasses the enum's canonical property name lookup. No comment explains the change. Impact: none observable unless the property key string ever drifts from the enum constant. Marked: no

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle → munit `FunFixture` per-test setup/teardown; each test receives its own `Connection`.
- Single `@Test localTimestampsInNonDSTZones` with an internal loop → 26 individual `tzFixture.test` cases, one per timezone; and the six named-TZ tests similarly split into individual fixture-backed cases.
- `assertEquals(expected, actual, msg)` (JUnit 5) → `assertEquals(obtained, expected, hint)` (munit); argument order swapped consistently throughout the file per framework convention.
- `checkDatabaseContents` column-index error message enriched with column number; functionally equivalent.
- `connect()` helper method inlined into fixture `setup`; structurally equivalent.
