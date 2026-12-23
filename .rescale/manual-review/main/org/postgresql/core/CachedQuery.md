# org/postgresql/core/CachedQuery.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/CachedQuery.scala
Verdict: S3
Coverage: original 6 members (constructor + 5 methods), port 6; missing: none

## Findings
None.

## Accepted adaptations
- Constructor assert (`key instanceof String || key instanceof CanEstimateSize`) is omitted; comment at Scala line 28-30 explains that Java assertions are off by default (`-ea` not set) while Scala's `assert` always evaluates — dropping it avoids changing runtime semantics. Marked.
