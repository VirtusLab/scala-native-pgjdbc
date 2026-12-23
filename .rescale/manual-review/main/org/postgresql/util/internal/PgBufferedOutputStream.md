# util/internal/PgBufferedOutputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/internal/PgBufferedOutputStream.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `writeInt2`/`writeInt4`: Java captures `byte[] buf = this.buf` as a local var for field-access micro-optimization; Scala uses the `val buf` field directly — semantically identical since `buf` is a `val` and cannot be reassigned.
- `write(byte[], int, int)`: Java mutates the `off`/`len` parameters in-place; Scala introduces `var o`/`var l` — idiomatic Scala, same logic.
- `writeZeros`: Java mutates the `len` parameter directly; Scala introduces `var remaining` — equivalent.
- `write(InputStream, int)`: `asInstanceOf[AnyRef]` boxing for GT.tr Java varargs — correct Scala/Java interop, no semantic change.
