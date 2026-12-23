# org/postgresql/Driver.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/Driver.scala
Verdict: OK
Coverage: original 18 methods, port 18; missing: none

## Findings
None.

## Accepted adaptations
- `doPrivileged`: reflection-based `AccessController` lookup removed; action is run directly. Java's `PrivilegedActionException` branch was unreachable on JDKs where `AccessController` was removed (the path pgjdbc already took); Scala Native never has the class. Marked.
- `getResources`: `ClassLoader.getResources` absent on Scala Native; returns empty enumeration, so `driverconfig.properties` is never loaded. Marked.
- Static initializer → companion object initializer; `Driver` class constructor calls `Driver.ensureInitialized()` so that a `ServiceLoader`-instantiated driver still triggers registration. Marked.
- `boundary`/`break` replaces `return null` throughout `parseURL`, `connect`, and `loadDefaultProperties`. Marked where non-obvious (e.g., the note that `break` cannot be used inside the `catch`-guarded block in `connect` because `boundary.Break` is an `Exception`).
- `timeout()`: early `return` inside a `try` converted to a flag variable (`isParsed`) to avoid a `break` that would throw on the Native unwinder. Marked.
- `parseURL` args loop: `for (token <- args)` replaced by an index `while` loop so that a `break(null)` inside a closure does not trigger the system unwinder. Marked.
- `ConnectThread`: Java `private static class` → Scala nested class inside the companion object. No instance members of `Driver` are accessed, so the move from non-static to object scope is transparent.
- Try-with-resources on `ResourceLock` expanded to explicit `try/finally` with `ignore.close()` throughout (no `AutoCloseable`-based sugar needed; semantics identical).
