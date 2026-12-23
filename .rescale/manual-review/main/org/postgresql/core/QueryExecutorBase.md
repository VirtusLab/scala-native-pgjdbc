# org/postgresql/core/QueryExecutorBase.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/QueryExecutorBase.scala
Verdict: OK
Coverage: original 53 methods, port 53; missing: none

## Findings
None.

## Accepted adaptations
- `boundary/break` replaces early `return` statements in `willHealViaReparse` — standard Scala Native idiom (noted in CLAUDE.md port hazards).
- `close()`: inverted `isClosed()` guard wraps the try-block instead of an early `return`; semantically identical.
- `addWarning`, `addNotification`, `getNotifications`, `getWarnings`: manual `try/finally` replaces Java try-with-resources for `ResourceLock`; semantically identical.
- `createQueryKey`: Java `String @Nullable ...` varargs becomes Scala `String*`; a comment explains the null guard added for Java-caller interop (`// A Java caller may pass a null String[] for the varargs parameter`); logic is preserved.
- `sendQueryCancel`: introduces a local `val stream` before assigning `cancelStream = stream` to avoid repeated nullable dereference; wire-protocol bytes and order are identical.
- `LruCache<Object, CachedQuery>` becomes `LruCache[AnyRef, CachedQuery]`; `borrowQueryByKey`/`createQueryByKey` parameter types changed from `Object` to `AnyRef` — exact Scala equivalent.
- `cancelSignalTimeout` stored as a constructor parameter captured by the class body rather than an explicit `private final` field; compiled result is identical.
- `@volatile` and `@MonotonicNonNull`/`@Nullable` Checker Framework annotations replaced by Scala `@volatile` and union types (`String | Null`, etc.); semantics preserved.
