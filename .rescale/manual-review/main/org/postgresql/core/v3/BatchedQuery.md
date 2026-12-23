# org/postgresql/core/v3/BatchedQuery.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/BatchedQuery.scala
Verdict: S3
Coverage: original 7 members (2 constructors + 5 methods), port 7 (3 constructors + 4 methods); missing: none

## Findings
None.

## Accepted adaptations
- [S3] Constructor merging: Java's public + private copy constructors become a private primary constructor + two Scala auxiliary constructors. The copy constructor accesses `src`'s `private val` fields (all declared in `BatchedQuery`'s primary constructor) instead of relying on Java's friend-access to `SimpleQuery`'s private fields. Comment at lines 23-26 marks this.
- [S3] For-loop-with-break to while: `for (; startIndex < endIndex; startIndex++) { if (!isDigit) break; }` is replaced with an equivalent `while (startIndex < endIndex && Character.isDigit(...))`. Marked with comment at Scala line 139.
- [S3] `java.lang.StringBuilder` used instead of `scala.collection.mutable.StringBuilder` to preserve the `append(CharSequence, start, end)` overload. Marked with comment at Scala lines 156-157.
- [S3] Java `assert` statement removed: the assertion `params != null || s.length() == length` is correctly identified as a no-op in production Java (requires `-ea` flag) and is commented out with that justification at Scala lines 199-201.
- [S3] `pos++` post-increment in method calls split into separate read + increment (`NativeQuery.appendBindName(s, pos); pos += 1`). Fully equivalent.
