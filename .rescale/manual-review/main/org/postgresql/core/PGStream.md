# org/postgresql/core/PGStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/PGStream.scala
Verdict: S3
Coverage: original 50 members (4 constructors + 46 methods), port 50; missing: none

## Findings

- [S3] `hasMessagePending()`: early `return false` inside try/catch body replaced by a `nothingPending` flag tested after the block. Impact: none — identical control flow. Marked: yes (comment at Scala line 259 explains the boundary.Break unwinder cost on Native).
- [S3] `changeSocket()`: Java `assert connection != socket` omitted. Impact: none — Java asserts are disabled by default; condition is never evaluated in production. Marked: yes (comment at Scala line 345).
- [S3] `PGStream(PGStream, int)` copy constructor: `socketFactory`, `hostSpec`, `maxSendBufferSize` are copied before the try block (they are arguments to the primary constructor call), whereas Java copies them after. Impact: none — these are immutable fields; ordering relative to the socket-settings try block does not matter. Marked: yes (Init companion object scaladoc explains Scala's mandatory primary-constructor-first rule and the socket-ordering concern).
- [S3] `receiveEOF()`: `Int.box(c)` added for explicit boxing when passing to `GT.tr(String, Object*)`. Impact: none — identical behavior to Java's implicit autoboxing. Marked: no, but this is a pure Scala idiom difference with zero observable effect.

## Accepted adaptations

- `boundary`/`break` replaces early `return` in `hasMessagePending`, `setEncoding`, `receiveEOF` (marked).
- `PGStream.Init` sentinel object introduced to distinguish the private field-initialising primary constructor from the deprecated public 3-arg constructor that has the same erased JVM signature (marked via Init scaladoc).
- Nullable fields (`encoding`, `encodingWriter`, `protocolVersion`) represented as `uninitialized` or `| Null` union types; all existing null-guard conditions are faithfully preserved.
- `byte[][] answer` becomes `Array[Array[Byte] | Null]` to model Java's default-null array elements; Tuple constructor receives the same nullable structure.
- Java package-private `gssEncrypted` mapped to `private[core]`, preserving the same access scope.
