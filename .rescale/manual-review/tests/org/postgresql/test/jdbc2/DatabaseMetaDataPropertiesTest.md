# test/jdbc2/DatabaseMetaDataPropertiesTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseMetaDataPropertiesTests.scala
Verdict: OK
Coverage: original 13 test cases, port 13; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `assertEquals(expected, actual)` argument order is correctly reversed to munit `assertEquals(obtained, expected)` throughout; test pass/fail semantics are unchanged.
- JUnit `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `BaseTest` / `conn.test` fixture pattern; setUp/tearDown logic (open/close DB) is handled by the base class.
- `assertNotNull(dbmd)` → `assert(dbmd != null)`: equivalent null check in munit.
- `assertTrue(x)`/`assertFalse(x)` → `assert(x)`/`assert(!x)`: standard munit equivalents.
