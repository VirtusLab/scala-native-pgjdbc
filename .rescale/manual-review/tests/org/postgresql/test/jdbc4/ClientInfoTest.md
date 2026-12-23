# test/jdbc4/ClientInfoTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ClientInfoTests.scala
Verdict: S2
Coverage: original 5 test cases, port 5; missing: none

## Findings
- [S2] `testExplicitSetAppNameNotificationIsParsed` — both `assertEquals` calls in the Java original include lambda-supplier failure messages (`() -> "set application_name='...' should be visible via con.getClientInfo(\"ApplicationName\")"` and `...con.getClientInfo().get(...)`). The port drops these entirely, leaving bare `assertEquals` calls with no diagnostic message. No comment explains the omission. Impact: test assertions still verify correct behavior and pass/fail correctly, but failure output loses the descriptive hint. Marked: no.
- [S2] Version-guard idiom: Java uses `if (!TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0)) { return; }` which causes the test to **pass** silently on old servers. The port uses `assume(TestUtil.haveMinimumServerVersion(...))` which causes munit to **skip/cancel** the test. These differ in reported outcome (passed vs skipped). The adaptation is idiomatic for munit but is not marked with an explanatory comment. Impact: no behavioral regression for the feature under test, but CI result reporting differs. Marked: no.

## Accepted adaptations
- `getAppName()` refactored to `getAppName(con: Connection)` to receive the connection from the munit fixture lambda rather than a class field — necessary due to the `conn.test { con => ... }` pattern replacing JUnit's `@BeforeEach`-set field.
- `assertNotNull(x)` → `assert(x != null)` and `assertTrue("".equals(x) || x == null)` → `assert(x == "" || x == null)`: equivalent Scala idioms.
- `conn.test("name") { con => ... }` replaces `@Test` + field `con` from `BaseTest4`: standard munit fixture pattern, no semantic change.
