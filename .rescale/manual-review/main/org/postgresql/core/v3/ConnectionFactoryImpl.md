# org/postgresql/core/v3/ConnectionFactoryImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/ConnectionFactoryImpl.scala
Verdict: S2
Coverage: original 12 methods + StartupParam inner class (3 helpers), port 12 + same; missing: none

## Findings

- [S2] `enableSSL` Scala line 854-860 vs Java line 603: Java uses a method-reference lambda `() -> String.format(...)` passed to `LOGGER.log(Level, Supplier)`. Scala uses an explicit `new Supplier[String] { override def get() = ... }` anonymous class. No behavioral difference (lazy evaluation is preserved, same log message), but the divergence is not explained by a comment. SAM conversion of a Scala lambda to `java.util.function.Supplier` works in Scala 3 on Native, so the anonymous class is unnecessary. Impact: none. Marked: no.

## Accepted adaptations

- `createSSPI`: `Reflect.lookupInstantiatableClass` / `getConstructor` / `newInstance` replaces `Class.forName` / `getDeclaredConstructor` / `newInstance` — marked with a detailed Javadoc comment explaining that Scala Native has no `java.lang.reflect.Constructor` and that `@EnableReflectiveInstantiation` performs the same by-name lookup.
- `openConnectionImpl`: `var connected: QueryExecutor | Null = null` while-loop replaces Java's `return queryExecutor` and labeled `continue` — marked with a benchmark-backed comment explaining that `boundary.Break` on Native triggers the system unwinder and was measured as expensive on the connection hot path.
- `enableGSSEncrypted`, `enableSSL`, `doAuthentication`, `runInitialQueries`: `boundary { ... break(...) ... }` replaces Java `return` statements throughout — consistent with the codebase-wide pattern documented in the `openConnectionImpl` comment; the Java-to-Scala-Native boundary/break trade-off is explained once at the method level, not repeated per use-site.
- `enableGSSEncrypted` 'G' case fallthrough: Java switch fallthrough from `'G'` to `default:` is reproduced as an explicit `throw` after the `if (gssStream != null) { break(...) }` guard — logic is identical.
- Null-safety `.nn` calls on `user`, `database`, `newStream`, `scramAuthenticator`, `sspiClient`, `password`, `gssStream` — Scala Native's explicit non-null narrowing; no behavioral change.
- `Int.box` / `Boolean.box` wrapping for vararg logger params — required by Scala Native's unified type system; no behavioral change.
