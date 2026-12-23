# largeobject/LargeObject.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/largeobject/LargeObject.scala
Verdict: OK
Coverage: original 16 methods, port 16; missing: none

## Findings
None.

## Accepted adaptations
- Constants `SEEK_SET`, `SEEK_CUR`, `SEEK_END` moved from `public static final` class fields to Scala companion object `val`s — idiomatic Scala, semantically identical for all callers.
- `@Nullable BaseConnection conn` parameter and field replaced with `BaseConnection | Null` union type; `.nn` non-null assertion used in `close()` and `getOutputStream()` — standard Scala Native null-safety pattern.
- Constructor: Java had two separate constructors; Scala uses a primary constructor plus a secondary `def this(...)` delegating to it. Initialization order (commitOnClose/conn before fd) is preserved.
- `protected` visibility changed to `protected[largeobject]` — equivalent package-scoped protection.
- `read(buf, off, len)`: introduces local `actual` instead of reusing `len` as Java does — functionally identical.
- `getOutputStream()`: returns `os.nn` after null-check — equivalent to Java returning `os` which is guaranteed non-null at that point.
- Early-return `return 0` in `read(buf, off, len)` retained as-is in Scala (early return is valid in Scala).
