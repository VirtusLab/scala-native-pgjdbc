# org/postgresql/ds/PGPoolingDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/PGPoolingDataSource.scala
Verdict: OK
Coverage: original 24 methods/members, port 24; missing: none

## Findings
None.

## Accepted adaptations
- `protected static ConcurrentMap dataSources` moved to companion object as `protected[postgresql] var`; comment explains that `protected[postgresql]` covers the full `org.postgresql` package hierarchy, reaching the same subclasses as Java's `protected static`. Marked.
- `setDataSourceName`: Java early-return on same-name (`if (same) return;`) rewritten as inverted outer condition (`if (!same) { body }`). Semantically equivalent. Comment marks the original Java pattern.
- `initialize()`, `close()`, `getPooledConnection()`: Java try-with-resources (`try (ResourceLock ignore = ...)`) converted to explicit try/finally with `ignore.close()`. Equivalent resource management.
- `getPooledConnection()`: Java `while (true) { ... break; }` converted to `var loop = true` / `loop = false`. Marked with comment. Semantically equivalent.
- `connectionClosed` and `connectionErrorOccurred`: Java `return` inside lock guard converted to if/else restructuring. Marked with comments. Semantically equivalent; lock is still released in all branches via finally.
