# org/postgresql/jdbc/PgConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgConnection.scala
Verdict: S2
Coverage: original ~143 methods (incl. ctor, static helpers, TransactionCommandHandler, AbortCommand), port all of them plus 1 helper (`newInstance`); missing: none

## Findings
- [S2] `makeSQLXML()` (Scala l.1486-1491) vs `return new PgSQLXML(this);` (Java l.1490-1492): the port throws `Driver.notImplemented(..., "makeSQLXML()")`, so `createSQLXML()` always fails with SQLFeatureNotSupportedException where pgjdbc returns an empty writable SQLXML. Impact: user-visible missing feature. Marked: yes (TODO, ISS-243 left open: `PgSQLXML` is still `abstract`, as confirmed in PgSQLXML.scala). The justification holds, but the stub must be removed when PgSQLXML is ported. Note also that the exception message names `makeSQLXML()`, not `createSQLXML()`.

No unmarked divergences found. Constructor side-effect order (fetch size, query timeout, prepare threshold, openConnection, version warning, SET SESSION queries, read-only, binary OIDs, stringtype, timestamp utils, COMMIT/ROLLBACK, type cache, initObjectTypes, cleaning action, core types, ApplicationName, LRU cache, replication flag, LazyCleaner registration) matches pgjdbc. Java field initializers are moved ahead of the constructor flow, and a comment explains this. All exception messages and SQLStates match, as do transaction, readonly, autocommit, savepoint, isValid, clientInfo and network-timeout logic.

## Accepted adaptations
- SQLPermission is replaced by permission-name strings, and the SecurityManager handles are always null, so `checkPermission` is a no-op. This matches pgjdbc's own state when SecurityManager is missing. Marked.
- `newInstance` helper (Reflect.lookupInstantiatableClass + getConstructor; NoSuchMethodException / InvocationTargetException) replaces `getDeclaredConstructor().newInstance()` in getObject and getXmlFactoryFactory. It ends in the same PSQLException branches. Marked.
- `ClassUtils.forName(..., null)` instead of passing `getClass().getClassLoader()`, and `ClassUtils.asSubclass` instead of `Class.asSubclass`. Marked.
- `createArrayOf`: a reference array with zero total leaves sends `{}` when reference-array types are erased on Native. This gives the same result as the JVM typed binary encoders. Marked (docs/ARRAYS.md 6.5).
- `leakHandle` is `private[jdbc]` so that the optimizer does not eliminate the field (premature LazyCleaner run). Marked.
- The `lockCondition` field is renamed `lockConditionField` because of a name clash with the method. Marked.
- Java field initializers are hoisted before the constructor flow to keep Java's initialization order. Marked.
- Idioms: try-with-resources becomes `Using.resource` or try/finally, `return` in setClientInfo becomes boundary/break, `protected` becomes `protected[jdbc]`, there is explicit boxing for log params, and Nullable is written as `| Null`.
