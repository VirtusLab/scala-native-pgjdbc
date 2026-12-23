# jdbc/PgConnectionCleaningAction.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgConnectionCleaningAction.scala
Verdict: OK
Coverage: original 4 methods (getTimer, releaseTimer, purgeTimerTasks, onClean), port 4; missing: none

## Findings
None.

## Accepted adaptations
- `try (ResourceLock ignore = lock.obtain())` (try-with-resources) replaced by manual `try { … } finally { ignore.close() }` throughout — semantically identical, standard Scala idiom.
- `@Nullable Timer cancelTimer` / `@Nullable Throwable openStackTrace` represented as `Timer | Null` / `Throwable | Null` with `.nn` non-null assertions after null-checks — correct Scala 3 explicit-nulls pattern.
- `LOGGER` moved to companion object (`object PgConnectionCleaningAction`) since Scala classes cannot have static members — equivalent to Java's `private static final Logger`.
- Class and constructor visibility changed from Java package-private to `private[jdbc]` — correct Scala equivalent for the same access scope.
