# test/jdbc2/optional/CaseOptimiserDataSourceTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CaseOptimiserDataSourceTests.scala
Verdict: S2
Coverage: original 1 test case, port 1; missing: none

## Findings

- [S2] `teardown` (port line 65) adds `bds = null` after `bds.setDisableColumnSanitiser(false)` — not present in the original `tearDown()`. For this single-test class the effect is unobservable, but the divergence is unmarked. Impact: none in practice; could matter if the class is ever extended or more tests added. Marked: no

- [S2] `setupDataSource` changed from `public static` to `private` (port line 32) — original is `public static`, callable from other test classes. Port makes it inaccessible outside the class. Unmarked change. Impact: other test suites that referenced `CaseOptimiserDataSourceTest.setupDataSource()` can no longer do so. Marked: no

- [S2] `initializeDataSource` and `getDataSourceConnection` changed from `protected` to `private` (port lines 26, 41) — original exposes these for subclassing; port narrows them. Impact: breaks any potential subclass pattern used in the pgjdbc test hierarchy, but no such subclass appears to exist in the current port. Marked: no

## Accepted adaptations

- JUnit `@BeforeEach`/`@AfterEach` replaced with munit `FunFixture` setup/teardown — standard JUnit→munit structural adaptation.
- Test body wraps `query` and `conn` in try-finally for resource safety; original relies on JVM cleanup. No semantic change.
- `protected Connection conn` field (declared but never assigned or used in original) omitted from port — dead code removal, no impact.
- `PSQLException` import removed from port since `initializeDataSource` no longer declares a checked exception (Scala does not require checked-exception declarations).
