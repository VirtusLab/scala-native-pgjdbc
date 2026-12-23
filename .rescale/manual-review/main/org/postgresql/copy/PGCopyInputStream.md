# copy/PGCopyInputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/PGCopyInputStream.scala
Verdict: OK
Coverage: original 18 methods (2 constructors + 3 private + 13 public), port 18; missing: none

## Findings
None.

## Accepted adaptations
- Constructor order swap (CopyOut overload declared before PGConnection+sql overload): required by Scala's rule that auxiliary constructors may only delegate to earlier-defined ones; marked with a comment at the top of the class.
- `buf.nn.length` / `data.nn(at)` / `data.nn` calls throughout: standard Scala Native non-null assertions replacing Java's implicit non-null access; semantically equivalent.
- `close()` restructured from `if-null-return` + trailing `this.op = null` to `if (op != null) { ... this.op = null }`: structurally equivalent; `this.op` is nulled on the same paths in both versions.
- `read()` inlines `at++` into a two-statement read + increment; result is identical.
