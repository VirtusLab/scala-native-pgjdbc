# org/postgresql/core/ResultHandlerDelegate.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ResultHandlerDelegate.scala
Verdict: OK
Coverage: original 8 methods, port 8; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable ResultHandler` field becomes `ResultHandler | Null` union type (Scala 3 explicit null safety).
- `delegate.nn.method(...)` replaces `delegate.method(...)` — standard Scala 3 explicit-null unwrap, no behavioral difference.
- `@Nullable` return types on `getException` / `getWarning` become `SQLException | Null` / `SQLWarning | Null` union types.
