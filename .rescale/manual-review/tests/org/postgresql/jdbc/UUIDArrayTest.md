# org/postgresql/jdbc/UUIDArrayTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/UUIDArrayTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4; missing: none

## Findings
- [S2] All 4 test methods: `assertDoesNotThrow(() -> TestUtil.openDB())` removed, replaced with bare `TestUtil.openDB()`. Functionally equivalent (test still fails if openDB throws), but the explicit no-throw assertion is gone. Marked: no.
- [S2] `uids1.asInstanceOf[Array[Object]]` and `uids2.asInstanceOf[Array[Object]]` in `createArrayOf` calls: Java's `UUID[]` is covariant to `Object[]` implicitly; Scala requires an explicit cast. Necessary language-level adaptation but no comment explaining the divergence. Marked: no.
- [S2] `@Arrays` JUnit 5 tag annotation (`org.postgresql.test.annotations.tags.Arrays`) absent from the Scala port. If the CI runner uses tag-based filtering (e.g. `-t arrays`), this test's grouping changes. No munit equivalent applied and no comment explaining the omission. Marked: no.

## Accepted adaptations
- JUnit 5 `@BeforeAll`/`@AfterAll` static methods → munit `beforeAll()`/`afterAll()` instance methods on suite: standard JUnit→munit mapping.
- `con` field moved from Java static to Scala instance field in companion-less class; equivalent because munit creates one suite instance and runs `beforeAll`/`afterAll` once per suite.
- Constants and test data (`TABLE_NAME`, `INSERT1/2`, `SELECT1/2`, `uids1`, `uids2`) moved to Scala companion object: idiomatic Scala equivalent of Java `private static final`.
- `try-with-resources` for `Statement` in setUp/tearDown → manual `try/finally stmt.close()`: equivalent resource management.
- `afterAll` adds `if con != null then` guard: defensive improvement, not a regression.
- JUnit `assertEquals(expected, actual)` argument order flipped to munit `assertEquals(obtained, expected)`: correct adaptation.
