# org/postgresql/util/OSUtil.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/OSUtil.scala
Verdict: S3
Coverage: original 2 methods, port 3; missing: none (extra overload added for testability)

## Findings
None.

## Accepted adaptations
- Extra overload `getUserConfigRootDirectory(env: Environment)` introduced so tests can supply a
  synthetic environment without reflection (Scala Native has no reflection-based system-stubs).
  Marked with a comment in `OSUtil.scala` (line 33–35) and documented in `Environment.scala`.
  `Environment.system` delegates directly to `System.getenv`, preserving null-on-unset semantics
  and identical runtime behavior on the main path.
