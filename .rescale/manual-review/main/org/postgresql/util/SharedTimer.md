# util/SharedTimer.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/SharedTimer.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `getTimer()`: omits `Thread.currentThread().getContextClassLoader()` save / `setContextClassLoader(null)` / restore around `new Timer(...)`. Scala Native has no class-loader hierarchy to leak, so the guard is meaningless. Comment in port explains this explicitly.
- Static members (`timerCount`, `LOGGER`, `TimerCleanup`) moved to the companion object — standard Scala idiom, fully equivalent.
- `try (ResourceLock ignore = lock.obtain())` rewritten as manual `try { ... } finally { ignore.close() }` — functionally identical; Scala lacks try-with-resources syntax.
