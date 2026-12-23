# org/postgresql/jdbc/AbstractBlobClob.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/AbstractBlobClob.scala
Verdict: S3
Coverage: original 11 methods, port 11; missing: none

## Findings
- [S3] `LOIterator.BUFFER_SIZE`: Java declares `private static final int BUFFER_SIZE = 8096` (class-level constant); Scala declares `private val BUFFER_SIZE = 8096` as an instance field. Each `LOIterator` instance allocates its own copy in Scala. No behavioral difference — same value, same usage — but wastes a word of heap per iterator. Marked: no (style/idiom; no functional consequence).

## Accepted adaptations
- All `try (ResourceLock ignore = lock.obtain())` try-with-resources blocks replaced by equivalent `try { ... } finally { ignore.close() }` patterns — correct Scala Native idiom, behavior identical.
- `for (LOIterator i = ...; i.hasNext(); position++)` converted to `while (continue && i.hasNext())` with `position += 1` at end of body and `continue = false` on match; `position` is incremented one extra time after the match iteration, but `position` is never read after the loop — only `tmpPosition`/`result` are returned, so the outcome is identical.
- Java enhanced for-each over `subLOs` in `free()` replaced by explicit `iterator()` + `while` loop — correct Scala Native idiom.
- `castNonNull(subLOs).add(...)` retained; equivalent to Java original.
- `private class LOIterator` initialization (constructor body in Scala) calls `getLo(false).seek(start.toInt)` directly in the class body — equivalent to Java's constructor.
- `getLo(false).size()` widened with explicit `.toLong` in `length()` — correct; Java widens implicitly.
