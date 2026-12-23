# test/plugin/AuthenticationPluginTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/AuthenticationPluginTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] `DummyAuthenticationPlugin.onGetPassword` (Scala `object DummyAuthenticationPlugin`) vs Java `private static Consumer<AuthenticationRequestType> onGetPassword`: Java's field is `private static`; in Java the outer class can access private members of its static nested class, so `testAuthPlugin` can assign the field. In Scala no such outer-accesses-inner-private privilege exists, so the field is promoted to `var` (public). The comment at the field acknowledges "plain private static field" and justifies only the `@volatile` addition; the visibility promotion itself is not mentioned. No test-behavior impact (the field is unreachable from code outside the test class hierarchy either way), but the divergence is unmarked. Impact: none in practice. Marked: no

## Accepted adaptations
- `override val munitTimeout = 30s` added — marked with comment explaining no JUnit `@Timeout` on the original; 30 s is munit's default made explicit to prevent hangs.
- `@volatile var onGetPassword` — `@volatile` addition is marked with comment explaining the driver calls the plugin on the connection thread, so it is defensive only.
- `try-with-resources` blocks in `testAuthPlugin`, `createRole`, and `dropRole` converted to manual `try/finally` with explicit `conn.close()` — standard Scala Native adaptation; semantics are identical.
- `DummyAuthenticationPlugin` moved from a `public static class` nested in the test class to a class inside the companion object `AuthenticationPluginTests` — the only idiomatic Scala equivalent for a static nested class.
- `assertEquals` argument order: JUnit 5 convention is `(expected, actual, message)`; munit convention is `(obtained, expected, hint)`. Both invocations compare the same values (`type`/`tpe` vs `expectedType`); the swap is a correct per-framework adaptation.
