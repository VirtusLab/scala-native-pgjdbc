# org/postgresql/ds/PGPooledConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/PGPooledConnection.scala
Verdict: S2
Coverage: original 19 methods (13 outer incl. 2 ctors, ConnectionHandler 5, StatementHandler 1 `invoke`), port 19 (each `invoke` split into per-branch methods plus hand-written proxy classes); missing: none

## Findings
- [S2] Comments above `ConnectionProxy.beginRequest/endRequest/setShardingKey*` (~L726) and `StatementProxy.enquoteLiteral/enquoteIdentifier/isSimpleIdentifier/enquoteNCharLiteral` (~L1073) vs JVM proxy dispatch of JDK default methods: the comments say the Native `java.sql.Connection`/`Statement` shims "carry no JDK default bodies", so these delegations "fail". That is stale. The shims (`scala-native-jdbc/src/main/scala/java/sql/Connection.scala` L185-213, `Statement.scala` L195+) now have JDK-equivalent default bodies, so the delegation behaves like pgjdbc on the JVM. Impact: none on behavior. The marked justification is simply wrong now and could mislead maintainers. Marked: yes (justification wrong)
- [S3] `isFatalState` uses `fatalClasses.exists(...)` in place of the for/return loop. `close()` and `fireConnectionError` invert the early return into an `if` block. Both are equivalent and annotated with `// Java:` comments. Marked: yes (partly; the `exists` rewrite is idiom)

Checked and faithful: the close/getConnection rollback, clearWarnings and setAutoCommit ordering; `fillInStackTrace` rethrow; listener snapshot plus lazy event creation; the fatal SQLState class list; handler `close` (rollback only when `!isXA`, ex rethrown after `fireConnectionClosed`); closed-check messages and SQLStates (`CONNECTION_DOES_NOT_EXIST`, `OBJECT_NOT_IN_STATE`); `isClosed()` is called outside the fire-on-fatal try, as in Java; statement `close`/`getConnection` semantics; the proxy interface sets (Statement+PG, Prepared+PG, Callable+PG). Every delegating override calls the same-named method on the physical object. The `invokePG` vs `invokePGUndeclared` choice matches the `throws` declarations in PGConnection/PGStatement.

## Accepted adaptations
- `java.lang.reflect.Proxy`/`InvocationHandler` replaced by the hand-written `ConnectionProxy`, `StatementProxy`, `PreparedStatementProxy` and `CallableStatementProxy`, with `invoke` split per branch (marked, justified: no reflection on Native).
- The JVM proxy's `UndeclaredThrowableException` wrapping is reproduced via `declaresSQLException`, `declaresSQLClientInfoException` and `declaresNothing` (marked).
- The unreachable `method.invoke(con|st, args)` fallback for other `Object` methods is dropped (marked: a JVM proxy only dispatches toString/equals/hashCode).
- The `asInstanceOf[PGConnection|PreparedStatement|CallableStatement|PGStatement]` casts stand in for `Method.invoke` on the declaring interface (marked; unreachable failure for pgjdbc-created objects).
