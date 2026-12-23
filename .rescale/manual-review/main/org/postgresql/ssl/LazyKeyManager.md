# ssl/LazyKeyManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/LazyKeyManager.scala
Verdict: OK
Coverage: original 8 methods, port 8; missing: none

## Findings
None.

## Accepted adaptations
- `readFileFully` promoted from private static method to companion object — standard Scala idiom, no behavioral change.
- Local vars `cf` and `certs` initialized to null in method bodies rather than left uninitialized as in Java — required by Scala; logic ensures they are always assigned before use (early return on exception path).
- `certfile.nn` and `keyfile.nn` null-assertion operators used in bodies after null-guard checks — appropriate explicit-nulls adaptation.
