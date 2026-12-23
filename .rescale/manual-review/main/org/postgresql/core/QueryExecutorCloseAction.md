# org/postgresql/core/QueryExecutorCloseAction.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/QueryExecutorCloseAction.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `volatile PGStream` field driven by `AtomicReferenceFieldUpdater` replaced with `AtomicReference[PGStream | Null]`. Scala Native provides no field-level reflection so `AtomicReferenceFieldUpdater.newUpdater` cannot be implemented; `AtomicReference` gives identical volatile-read + CAS semantics. Marked with an explanatory comment at the declaration site.
- `close()` and `sendCloseMessage()`: early-`return`-on-closed restructured to `if (!isClosed()) { ... }` guards — logically equivalent, idiomatic Scala.
- `LOGGER` moved to companion object; accessed via `import QueryExecutorCloseAction.LOGGER` — standard Scala/Native adaptation, no behavioral change.
