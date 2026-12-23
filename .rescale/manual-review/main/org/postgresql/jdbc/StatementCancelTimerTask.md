# jdbc/StatementCancelTimerTask.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/StatementCancelTimerTask.scala
Verdict: S2
Coverage: original 2 methods (cancel, run), port 2; missing: none

## Findings
- [S2] Constructor parameter type `PgStatement | Null` vs Java `PgStatement` (non-null): The Scala constructor accepts a nullable `PgStatement` where the original only accepts non-null. The field is declared `private var statement: PgStatement | Null` and doubles as the constructor parameter, so callers can pass `null`. In Java the field is nullable (`@Nullable`) but the constructor parameter is not. No observable impact in practice since all callers within the package pass a live statement, but the divergence is unmarked.

## Accepted adaptations
- `s.nn.cancelIfStillNeeded(this)` — `.nn` is the correct Scala Native nullability assertion after the `if (s != null)` guard; equivalent to the unguarded Java call.
- Local variable renamed from `statement` to `s` to avoid shadowing the field — no logic change.
- `private[jdbc]` visibility — equivalent to Java package-private.
- Catch comment abbreviated; behavioral swallow of `Throwable` is preserved.
