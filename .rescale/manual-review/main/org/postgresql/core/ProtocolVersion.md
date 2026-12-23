# org/postgresql/core/ProtocolVersion.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ProtocolVersion.scala
Verdict: S2
Coverage: original 4 methods (fromMajorMinor, getMajor, getMinor, toString), port 4; missing: none

## Findings
- [S2] `fromMajorMinor` body — Java uses an explicit for-each loop over `values` with an early `return` on match; the port uses `cachedValues.find(v => ...)` + `Option` pattern-match. The logic is semantically identical (same search, same exception on no-match, same result on match), but the restructuring is unmarked. Impact: none observable. Marked: no.

## Accepted adaptations
- `private static final ProtocolVersion[] values = values()` → companion `private val cachedValues: Array[ProtocolVersion] = ProtocolVersion.values`: marked with an inline comment explaining the mapping.
- `GT.tr(..., major, minor)` (implicit autoboxing in Java) → `GT.tr(..., Integer.valueOf(major), Integer.valueOf(minor))` (explicit boxing in Scala): functionally identical, correct adaptation for Scala's varargs.
- Scala 3 `enum` with `extends java.lang.Enum[ProtocolVersion]` and companion `object` for static members: standard JVM-compatible Scala 3 enum pattern.
