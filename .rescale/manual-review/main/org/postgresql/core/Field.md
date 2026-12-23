# org/postgresql/core/Field.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Field.scala
Verdict: OK
Coverage: original 13 methods, port 13; missing: none

## Findings
None.

## Accepted adaptations
- `isTypeInitialized`: Java uses `pgType != NOT_YET_LOADED` with `@SuppressWarnings("ReferenceEquality")` for a reference-identity sentinel check; the port correctly uses `pgType ne NOT_YET_LOADED` (Scala reference inequality). The comment in the port explains the reason.
- `NOT_YET_LOADED` sentinel moved to companion object `Field`; still allocated with `new String(...)` to prevent interning, preserving the reference-identity guarantee.
- `TEXT_FORMAT` / `BINARY_FORMAT` moved to companion object as `val` instead of `static final int`; functionally equivalent.
- `@Nullable FieldMetadata` replaced by `FieldMetadata | Null`; standard Scala 3 / Scala Native nullable representation.
- Java constructor chaining (`this(...)`) replaced by Scala auxiliary constructors delegating to the primary constructor; semantics identical.
