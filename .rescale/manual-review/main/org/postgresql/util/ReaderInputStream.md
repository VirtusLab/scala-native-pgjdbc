# util/ReaderInputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ReaderInputStream.scala
Verdict: S2
Coverage: original 5 methods (constructor x2, advance, read, read(byte[],int,int), close) + checkEncodeResult, port 5 methods + checkEncodeResult in companion; missing: none

## Findings
- [S2] `read(byte[], int, int)`: parameters `off` and `len` are renamed to `offset` and `length` and introduced as local `var`s (Scala parameters are immutable `val`). The behavior is identical, but no comment explains the structural change. Impact: none — purely equivalent restructuring. Marked: no

## Accepted adaptations
- Three Java `assert` statements in `advance()` are commented out with an explicit note ("Java assert (disabled by default, no -ea), not executed"). Justified: Java asserts are no-ops without `-ea`; Scala has no equivalent assert that matches JVM semantics here.
- `private static` members (`DEFAULT_CHAR_BUFFER_SIZE`, `checkEncodeResult`) moved to the companion object. Idiomatic Scala, fully equivalent.
- `private[util]` on the primary (2-arg) constructor accurately models the Java package-private 2-arg constructor; the public secondary (1-arg) `def this(reader: Reader)` correctly models the Java public 1-arg constructor.
