# org/postgresql/xa/PGXAConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xa/PGXAConnection.scala
Verdict: S1
Coverage: original 15 methods, port 15; missing: none

## Findings

- [S1] `commitOnePhase` line 541 (Java) vs Scala line 1106: null-receiver swap on `currentXid.equals(xid)`. Java calls `currentXid.equals(xid)` where `currentXid` is `@Nullable`; if `currentXid == null` and `committedOrRolledBack == true` (the first guard at line 533 only throws when BOTH conditions hold), this NPEs in the JVM. The Scala port writes `xid.equals(currentXid)` instead, so `xid.equals(null)` returns false, the condition evaluates to `!false || true` = true, and a correct `XAER_NOTA` `PGXAException` is thrown. Behavior change: NPE → proper XAException on a reachable retry path (TM retries one-phase commit after a successful first run). Marked: no.

## Accepted adaptations

- `Proxy.newProxyInstance(…, new Class[]{Connection.class, PGConnection.class}, handler)` replaced by hand-written `ConnectionProxy` extending `Connection` and `PGConnection` directly; every method delegates to `ConnectionHandler.invoke`/`invokeEquals`/`invokePG`. Marked with inline comments in the port (lines 98–103, 107–117, 179–188).
- `InvocationHandler.invoke(proxy, method, args)` / `Method.invoke(con, args)` / `InvocationTargetException` unwrapping replaced by typed `invoke[T](methodName, args*)(method: Connection => T)` lambdas; exceptions propagate unwrapped by construction. Marked at lines 140–144.
- `Proxy.isProxyClass(arg.getClass()) && Proxy.getInvocationHandler(arg) instanceof ConnectionHandler` replaced by `arg match { case p: PGXAConnection#ConnectionProxy => … }`. Semantically equivalent (matches any proxy from any PGXAConnection). Marked at lines 159–161.
- `setSavepoint()` / `setSavepoint(name)` route through the handler with method name `"setSavepoint"` (lowercase p), which correctly does not match the pgjdbc guard string `"setSavePoint"`. Marked at lines 381–382.
- Private static fields/methods (`LOGGER`, `mapSQLStateToXAErrorCode`, `isPostgreSQLIntegrityConstraintViolation`) moved to the companion object `PGXAConnection`. Standard Scala idiom.
- `flags` / `flag` integer arguments boxed with `Integer.valueOf(…)` for `GT.tr` varargs — identical runtime behavior.
