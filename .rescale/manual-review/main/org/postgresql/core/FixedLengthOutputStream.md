# org/postgresql/core/FixedLengthOutputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/FixedLengthOutputStream.scala
Verdict: OK
Coverage: original 4 methods (constructor, write(int), write(byte[],int,int), remaining, verifyAllowed), port 4; missing: none

## Findings
None.

## Accepted adaptations
- No `throws IOException` declarations: standard Scala adaptation (no checked exceptions exist in Scala); applies to `write(int)`, `write(byte[],int,int)`, and `verifyAllowed`.
- Constructor parameters `size` and `target` are stored as private vals (Scala idiom) rather than explicit `private final` fields; behavior is equivalent.
