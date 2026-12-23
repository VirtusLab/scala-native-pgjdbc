# test/ssl/PKCS12KeyManagerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PKCS12KeyManagerTests.scala
Verdict: S2
Coverage: original 1 test cases, port 1; missing: none

## Findings
- [S2] `issuers: Array[Principal]` vs Java `new X500Principal[]{testPrincipal}` (`X500Principal[]`): The port widens the array element type from `X500Principal` to `Principal`. Scala arrays are invariant, so `Array[X500Principal]` cannot be passed where `Array[Principal]` is expected; using `Array[Principal]` is a forced adaptation. No comment explains the change. The runtime behavior is identical — the actual element is still an `X500Principal` and `chooseClientAlias` receives it the same way. Impact: none observable. Marked: no.

## Accepted adaptations
- Inner static class `TestCallbackHandler` promoted to top-level `PKCS12KeyManagerTestCallbackHandler` — Scala objects cannot have static inner classes; the rename avoids a collision with any other `TestCallbackHandler`.
- JUnit 5 `assertNotNull`/`assertNull` replaced with munit `assertNotEquals`/`assertEquals` against `null` with descriptive messages — semantically equivalent; both fail iff the value is null/non-null respectively.
- `for` loop with `continue` in the callback handler replaced by Scala pattern match — logic is equivalent: PasswordCallback sets the password if non-null, any other type throws `UnsupportedCallbackException`.
