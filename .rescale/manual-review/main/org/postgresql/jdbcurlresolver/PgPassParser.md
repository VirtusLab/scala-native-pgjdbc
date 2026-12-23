# org/postgresql/jdbcurlresolver/PgPassParser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbcurlresolver/PgPassParser.scala
Verdict: S3
Coverage: original 8 members (constructor + 7 methods), port 9 members (constructor + 7 ported + 1 added overload `getPassword(…, env)`); missing: none

## Findings
None.

## Accepted adaptations
- `env: Environment` injection (marked "Not in pgjdbc"): class constructor gains `env` parameter; `System.getenv().get(…)` replaced by `env.getenv(…)` in `findPgPasswordResourceName`; `OSUtil.getUserConfigRootDirectory()` replaced by `OSUtil.getUserConfigRootDirectory(env)`. All part of the same marked adaptation for test-time environment injection without mutating process state.
- Extra `getPassword(hostname, port, database, user, env: Environment)` public overload (marked "Not in pgjdbc"): the original single-arg-set `getPassword` delegates to this overload with `Environment.system`, preserving the public API.
- `boundary/break` replaces `return`/`break`/`continue` throughout (`findPassword`, `extractPassword`, `checkForPattern`, `findPgPasswordResourceName`): standard Scala Native idiom; all control-flow paths are equivalent.
- `Using.resource` replaces Java try-with-resources in `findPassword` and `parseInputStream`: equivalent resource lifecycle.
- Static methods moved to companion object, instance fields promoted to constructor parameters: standard Scala idiom; no behavioral change.
