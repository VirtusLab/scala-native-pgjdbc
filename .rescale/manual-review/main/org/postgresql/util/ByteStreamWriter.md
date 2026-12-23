# org/postgresql/util/ByteStreamWriter.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ByteStreamWriter.scala
Verdict: OK
Coverage: original 2 methods + 1 static factory + 1 nested interface method, port same; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface ByteStreamWriter` → Scala `trait ByteStreamWriter` with companion object: standard Scala idiom; static interface member `of` moved to companion object, nested `ByteStreamTarget` interface moved to companion object as a trait.
- Varargs `ByteBuffer... buf` → `buf: ByteBuffer*`; `buf` passed directly in Java vs `buf.toArray` in Scala before passing to `ByteBuffersByteStreamWriter` — functionally equivalent since the Scala `Seq` is materialized to `Array[ByteBuffer]` just as the Java varargs backing array.
- Unused `import java.io.InputStream` from the Java original correctly omitted.
