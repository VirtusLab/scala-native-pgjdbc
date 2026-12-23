# largeobject/BlobOutputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/largeobject/BlobOutputStream.scala
Verdict: OK
Coverage: original 6 methods, port 6; missing: none

## Findings
None.

## Accepted adaptations
- `try-with-resources` for `ResourceLock` replaced by explicit `try { ... } finally { ignore.close() }` — standard Scala idiom, semantically identical.
- Mutable Java method parameters (`off`, `len` in `write(byte[], int, int)`) replaced by local `var currentOff`/`var remaining` because Scala parameters are `val` — logic is identical.
- Static field `DEFAULT_MAX_BUFFER_SIZE` moved to companion object `BlobOutputStream` — idiomatic Scala, access is equivalent.
- Nullable `LargeObject` returned from `checkClosed` via `.nn` to satisfy Scala 3 explicit-nulls — same semantics as the Java null-check plus return.
- Explicit `Long.box`/`Int.box` calls in `GT.tr` vararg positions — required by Scala's stricter boxing for `Object*` varargs, no behavioral change.
