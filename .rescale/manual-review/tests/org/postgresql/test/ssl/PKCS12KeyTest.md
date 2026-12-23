# test/ssl/PKCS12KeyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PKCS12KeyTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] `val issuers: Array[java.security.Principal]` vs `X500Principal[] issuers`: The original declares the array as `X500Principal[]` and relies on Java's covariant array rules to pass it to `chooseClientAlias(String[], Principal[], Socket)`. The port widens the declared element type to `java.security.Principal` to satisfy Scala's invariant `Array`. Semantics are identical at runtime (same elements, same call), but the adaptation is not marked with a comment. Impact: none observable; the forced widening is a natural Scala adaptation but should be noted. Marked: no

## Accepted adaptations
- `TestGoodClientP12`: try-with-resources replaced by try/finally with `TestUtil.closeDB(conn)` — standard Scala idiom, equivalent resource management.
- `TestChooseClientAlias`: `assertNotNull(x)` / `assertNull(x)` replaced by munit's `assertNotEquals(x, null)` / `assertEquals(x, null)` — semantically equivalent.
- `TestCallbackHandler` moved from inner `public static class` inside `PKCS12KeyTest` to a top-level class in the same file — no behavioral impact; Scala does not require inner classes for this pattern.
- `TestCallbackHandler.handle`: the `continue` after `pwdCallback.setPassword(password)` in the original Java loop has no effect (no code follows it in the loop body); the port's pattern-match equivalent is semantically identical.
