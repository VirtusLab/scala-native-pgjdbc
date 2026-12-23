# org/postgresql/core/v3/QueryExecutorImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/QueryExecutorImpl.scala
Verdict: S3
Coverage: original 97 methods (+ constructor, static init, 2 anonymous ResultHandler classes, 1 anonymous fetch delegate), port 98 (all 97 + `ensureInitialized`); missing: none

## Findings
- [S3] every `try (ResourceLock ignore = lock.obtain())` vs Java try-with-resources: ported as `val ignore = lock.obtain(); try … finally ignore.close()`. The only difference is suppressed-exception handling if `close()` throws. `ResourceLock.close()` (unlock of a held lock) does not throw on these paths. Impact: none observable. Marked: no (standard idiom)
- [S3] Working-tree state (uncommitted diff): the earlier marked `CleanupReference` (a WeakReference subclass) workaround was removed. `parsedQueryMap`/`openPortalMap` are back to `PhantomReference`, exactly as in pgjdbc. I checked that javalib 0.5.14 (the version in project/plugins.sbt) has the GC clear and enqueue phantom referents (`Reference.scala`: "Immix and Commix clear weak and phantom referents"), so the faithful version is valid on Native. Boehm GC is not covered by this check. Marked: n/a (faithful)

I compared every other member line by line and found it faithful. This covers all wire messages (Parse/Bind/Describe/Execute/Close/Sync/Query/FunctionCall/CopyFail/CopyDone/CopyData) with their length arithmetic, field order and pending-queue bookkeeping. It also covers every exception message, SQLState and cause, the `deallocateEpoch` short overflow (`(x+1).toShort`), the boundary/break translations of return/break/continue (including the per-case `break` in COMMAND_COMPLETE and READY_FOR_QUERY), the do/while loops in cancelCopy/endCopy, and the `nextUniqueID++` post-increment semantics.

## Accepted adaptations
- `QueryExecutorImpl.ensureInitialized()` in the class body forces the companion initializer, so `Encoding.canonicalize(...)` runs before the first ParameterStatus is read. This copies Java's static-initializer ordering (marked).
- Constructor body split: `adaptiveFetchCache`/`allowEncodingChanges`/`cleanupSavePoints`/`replicationProtocol` are vals, and `readStartupMessages()` is the last statement of the class body, so every field initializer runs first, as in Java (marked, lines 208-210, 897-898, 3975-3977). V3ReplicationProtocol is built before the later fields are initialized, but it only stores its arguments, so this is harmless.
- `processCopyResults`: the early `return null` became if/else to avoid nested boundaries (Native throw/unwinder cost) (marked).
- `interpretCommandStatus`: the `return` in the catch became a `parsed` flag (marked, same reason).
- `processNotifies`: the trailing `continue` in case 'A' was dropped because it is the last statement of the loop body (marked).
- Java `assert` statements are commented out with notes (Java runs with asserts disabled by default) (marked).
- The `MAX_BUFFERED_RECV_BYTES`/`NODATA_QUERY_RESPONSE_SIZE_BYTES`/`UNNAMED_PORTAL`/`NO_FIELDS`/`LOGGER`/`startsWithIgnoreCase` statics moved to the companion object (noted at line 694; idiomatic).
