# org/postgresql/util/ByteBufferByteStreamWriter.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ByteBufferByteStreamWriter.scala
Verdict: OK
Coverage: original 2 methods (getLength, writeTo), port 2; missing: none

## Findings
None.

## Accepted adaptations
- `writeTo`: Java try-with-resources (`try (WritableByteChannel c = ...) { c.write(buf); }`) converted to explicit `try`/`finally` with `c.close()` — semantically identical (both guarantee channel is closed on normal exit and on exception); standard Scala idiom since Scala has no try-with-resources syntax.
