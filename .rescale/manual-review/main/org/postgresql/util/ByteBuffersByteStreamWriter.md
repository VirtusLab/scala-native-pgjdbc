# util/ByteBuffersByteStreamWriter.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ByteBuffersByteStreamWriter.scala
Verdict: S2
Coverage: original 3 members (constructor, getLength, writeTo), port 3; missing: none

## Findings
- [S2] `writeTo` early-exit loop (Scala lines 31-33) vs Java lines 45-50: Java breaks out of the `allArraysAreAccessible` scan as soon as it finds a buffer without array backing; the Scala port drops the `break` and iterates all remaining buffers. The final value of `allArraysAreAccessible` is correct either way (pure performance divergence), but the deviation is unmarked. Impact: negligible at runtime, but Scala Native's `boundary/break` idiom was available to preserve the early exit if desired. Marked: no.

- [S2] `try-with-resources` → `try { … } finally c.close()` (Scala lines 46-57): Java uses a try-with-resources block to auto-close the `WritableByteChannel`; the Scala port uses an explicit `try/finally`. Semantically equivalent (channel is always closed, including on exception). Standard Scala idiom but not annotated. Marked: no.

## Accepted adaptations
- Varargs constructor `ByteBuffer... buffers` changed to `Array[ByteBuffer]` — idiomatic Scala, no behavior change.
- `WritableByteChannel` type is inferred rather than explicitly imported — normal Scala type inference.
