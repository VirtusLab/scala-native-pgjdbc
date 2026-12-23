# jdbc/PgStatement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgStatement.scala
Verdict: OK
Coverage: original ~61 methods + 5 StatementResultHandler methods = ~66 total, port ~66; missing: none

## Findings
None.

## Accepted adaptations
- `cancelTimerTask`: `private volatile @Nullable TimerTask` + `AtomicReferenceFieldUpdater` → `AtomicReference[TimerTask | Null]`; marked at line 72-75.
- `statementState`: `private volatile StatementCancelState` + `AtomicReferenceFieldUpdater` → `AtomicReference[StatementCancelState]`; marked at line 88-90.
- `isClosed`: `private volatile int` + `AtomicIntegerFieldUpdater` → `AtomicInteger isClosedFlag`; marked at line 133-135.
- `close()`: `if (!IS_CLOSED_UPDATER.compareAndSet(...)) return` → `if (isClosedFlag.compareAndSet(...)) { ... }` — logically identical, inversion of the guard.
- `rsHoldability` field renamed to `rsHoldabilityField` to avoid clash with constructor parameter of same name in Scala; marked at line 56-58.
- `closeOnCompletion` field renamed to `closeOnCompletionFlag` to avoid clash with `closeOnCompletion()` method (Scala fields and methods share one namespace); marked at line 60-62.
- try-with-resources (`try (ResourceLock ignore = lock.obtain())`) → manual `val rl = lock.obtain(); try { ... } finally rl.close()` throughout; standard Scala Native adaptation.
- `startTimer()`: early-return on `timeout == 0` restructured to `if (timeout != 0) { ... }` — equivalent.
- `result = firstUnclosedResult = currentResult` (Java right-to-left chained assignment) → two separate assignments in Scala; final state identical.
- `StatementResultHandler.append`: `lastResult = results = newResult` → two separate statements; identical final state.
- `createQueryKey(sql, ..., columnNames)` varargs call: Java passes null array reference directly; Scala uses `columnNames.asInstanceOf[Array[String]]*`; comment at line 325 explains the intent. JVM semantics for spreading a null array reference are identical.
- `isClosed()`: `isClosed == 1` (volatile int) → `isClosedFlag.get() == 1` (AtomicInteger); same visibility guarantee.
- `cancel()`: volatile field read `statementState == IDLE` → `statementState.get() == IDLE`; same semantics.
- `setPrepareThreshold`: `newThreshold = 1` (mutating parameter) → local `var t`; equivalent (Scala method params are val).
- `setFetchDirection`: `switch` with fall-through → Scala `match` with `|` patterns; equivalent.
- `unwrap`: `iface.cast(this)` returns `T`; Scala adds `.asInstanceOf[T]` to satisfy type checker; same runtime behavior.
- `getTimestampUtils()`: return `timestampUtils` (non-null after lazy init) → `timestampUtils.nn` to satisfy Scala's null-safety; equivalent.
