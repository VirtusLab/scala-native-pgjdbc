# jdbc/TypeInfoCache.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/TypeInfoCache.scala
Verdict: OK
Coverage: original 30 methods, port 30; missing: none

## Findings

None.

## Accepted adaptations

- Static fields (`LOGGER`, `types`, `TYPE_ALIASES`) and static methods (`getSQLTypeQuery`, `getSQLTypeFromQueryResult`) moved to companion object — standard Scala idiom, semantically identical.
- `static {}` initializer block replaced by `locally {}` in companion object — identical execution semantics.
- `try (ResourceLock ignore = lock.obtain())` (try-with-resources) replaced by `val ignore = lock.obtain(); try { ... } finally ignore.close()` — identical resource-release guarantees.
- `boundary { ... break(x) ... }` replaces Java early `return` inside lock-holding try blocks; placement (boundary inside try, not wrapping it) is explained by a comment in every affected method citing the Native unwinder cost on cache-hit paths (docs/benchmark-results/2026-11-21-cpu.md). Logic is preserved exactly.
- Explicit `Integer.valueOf(...)` and `Character.valueOf(...)` boxing in place of Java autoboxing — same runtime values.
- `hstore` class name: `Map.class.getName()` (Java) vs `classOf[JMap[?, ?]].getName()` (Scala) — both resolve to `"java.util.Map"`.
- `castNonNull` called on `rs.getLong(...)` (primitive `long`/`Long`) in `cacheSQLTypes` — `castNonNull[Long]` is a no-op for a primitive; identical to Java.
- `Object[][]` type array replaced by `Array[Array[AnyRef]]` with explicit `Integer.valueOf` entries — same values and ordering.
