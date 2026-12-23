# jdbc/ScramTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ScramTests.scala
Verdict: S3
Coverage: original 3 test methods (passwordWithSpace ×5, passwordWithoutSpace ×5, invalidPasswords ×2), port 3 for-loops producing same 12 cases; missing: none

## Findings
- [S3] `afterAll` null-guard on `con` vs no guard in original `tearDown`: port adds `if con != null then` to prevent a secondary NPE when `beforeAll` fails. Marked with an inline comment explaining the rationale. No behavior change on the happy path. Marked: yes
- [S3] `munitTimeout = Duration(60, "s")` vs no explicit timeout in original: added to accommodate PBKDF2/SCRAM handshake latency above munit's 30s default. Marked with inline comment. Marked: yes
- [S3] `passwordWithSpace` drops `assertDoesNotThrow` wrapper: in munit any thrown exception fails the test, so the assertion is structurally equivalent. Marked with `// assertDoesNotThrow: an exception fails the test`. Marked: yes
- [S3] `invalidPasswords` drops JUnit `assertThrows` failure-clue string `"SCRAM connection attempt with invalid password should fail"`: munit's `intercept` has no such parameter. Test still asserts the exception type and message. Marked with inline comment. Marked: yes
- [S3] Unicode literals `"q w e r t　y"` written literally instead of `"q\u00A0w\u2000e\u2003r\u2009t\u3000y"`: comment explicitly states the literal holds the same code points as the original escape sequence. Marked: yes
- [S3] `passwordWithoutSpace` replaces Java stream pipeline (`codePoints().filter(...).collect(...)`) with a manual `while` loop iterating `codePointAt`/`charCount`: semantically identical code-point-by-code-point filtering; Java streams API unavailable on Scala Native. Marked with `// passwd.codePoints()...` reference comment. Marked: yes

## Accepted adaptations
- JUnit 5 `@BeforeAll`/`@AfterAll`/`@ParameterizedTest`/`@ValueSource`/`@MethodSource` replaced by munit `beforeAll`/`afterAll` and `for`-loop `test(...)` registration — expected structural translation.
- `assertThrows` → munit `intercept[SQLException]` with equivalent semantics.
- `try`-with-resources for `Connection`/`Statement`/`ResultSet` → manual `try/finally` blocks (no ARM in Scala Native's target environment to the same degree; equivalent resource cleanup).
- `DriverManager.getConnection(..., password.asInstanceOf[String])` correctly passes `null` as a `String` parameter, matching the Java call where the parameter type is already `String`.
