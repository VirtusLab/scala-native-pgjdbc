# largeobject/BlobInputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/largeobject/BlobInputStream.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- try-with-resources (`try (ResourceLock ignore = lock.obtain())`) replaced by explicit `try/finally { ignore.close() }` throughout — no AutoCloseable support in Scala Native javalib; semantics are identical.
- `@Nullable LargeObject lo` / `byte @Nullable [] buffer` replaced by union types (`LargeObject | Null`, `Array[Byte] | Null`) with `.nn` calls for Scala 3 explicit-nulls; logic unchanged.
- Constructor chain reordered (primary is 3-arg; secondary 1-arg calls 2-arg which calls primary) with a comment explaining the Scala constraint; observed behavior is identical to Java.
- `buffer.nn.length` and `buffer.nn` used after `lo.read(...)` write to `buffer` — safe because the assignment always makes it non-null before use.
- `Int.box` / `Long.box` calls added for GT.tr varargs — required for Scala Native boxing; no behavior difference.
