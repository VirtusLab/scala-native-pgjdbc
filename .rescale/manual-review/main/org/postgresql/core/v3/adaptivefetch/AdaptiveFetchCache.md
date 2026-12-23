# org/postgresql/core/v3/adaptivefetch/AdaptiveFetchCache.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/adaptivefetch/AdaptiveFetchCache.scala
Verdict: S3
Coverage: original 7 methods, port 7; missing: none

## Findings
- [S3] Field declarations widened to `private[adaptivefetch]` and `minimumAdaptiveFetchSize` changed from `val` to `var`: marked with comment at Scala lines 30-32 citing absence of reflection in Scala Native. All other logic is faithful.

## Accepted adaptations
- `private[adaptivefetch]` visibility instead of `private` on all fields (including `adaptiveFetchInfoMap`, `adaptiveFetch`, `minimumAdaptiveFetchSize`, `maximumAdaptiveFetchSize`, `maximumResultBufferSize`): marked; no reflection available in Scala Native, so tests access fields via package-private scope.
- `minimumAdaptiveFetchSize` declared `var` instead of `val` (Java `final int`): marked; same reason — test infrastructure writes the field directly instead of using reflection.
- Field type inferred as `HashMap` (concrete) rather than the `Map` interface declared in Java: no behavioral difference; all call sites use the same map operations.
- `(int)(maximumResultBufferSize / maximumRowSizeBytes)` expressed as `.toInt` in Scala: idiomatic, identical semantics.
