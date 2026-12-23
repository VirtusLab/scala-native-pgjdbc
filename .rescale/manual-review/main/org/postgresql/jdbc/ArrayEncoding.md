# org/postgresql/jdbc/ArrayEncoding.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/ArrayEncoding.scala
Verdict: S3
Coverage: original 73 methods (incl. anonymous encoder members), port 73 + 9 added Scala Native helpers (ComponentType, componentTypeOf x2, elementKindOf, combineComponentTypes, leastCommonSuperclass, countArrayLeaves, lookupEncoder, referenceArrayTypesErased); missing: none

## Findings
- [S3] `getArrayEncoder` (Scala 1323-1374) vs Java 1123-1165: `getComponentType()` / map lookup / `Object.class.isAssignableFrom` are routed through `componentTypeOf` / `lookupEncoder` / `ComponentType.isReference()`. On the JVM (`referenceArrayTypesErased == false`) these reduce exactly to pgjdbc's calls; the walk, dimension counting, 2D vs recursive choice and the three `Invalid elements {0}` / INVALID_PARAMETER_TYPE throws are preserved. On Native the element type is inferred from elements, so a declared `Object[]` holding only Strings selects STRING_ARRAY (oid VARCHAR_ARRAY, binary-capable) where pgjdbc on the JVM would select OBJECT_ARRAY, and an empty/all-null `String[]` selects OBJECT_ARRAY (default oid 0) where pgjdbc selects STRING_ARRAY. Impact: unavoidable given erased reference array types on Scala Native; documented in docs/ARRAYS.md 6.x. Marked: yes
- [S3] All Java `assert` statements (NumberArrayEncoder, FixedSizePrimitiveArrayEncoder, BOOLEAN_OBJ_ARRAY, STRING_ARRAY, BYTEA_ARRAY, RecursiveArrayEncoder ctor) replaced by comments. Impact: none (asserts are off without -ea). Marked: yes

## Accepted adaptations
- `ComponentType` virtual component type with element-based inference and cycle guard (identity set) for Native's untyped `ObjectArray`; JVM path short-circuits to pgjdbc behaviour.
- `countArrayLeaves` helper added for callers (setObjectArray / createArrayOf `{}` handling); new code, marked, not part of pgjdbc's class.
- `sb.append(array(i).toInt)` for `short[]` mirrors Java's widening to `append(int)`.
- `java.lang.reflect.Array` used as `JArray`; `long.class` etc. as `java.lang.Long.TYPE`; static initializer as `locally {}`; for-loops as while-loops; `return` used only in plain method bodies (no non-local returns).
- Wire bytes (headers at offsets 0/4/8/12/16, per-element length prefix, -1 for null, primitive `bytes(idx+3)=N` length trick, BYTEA "no null" flag 0 quirk) and text forms (NULL, quoting, `"\\\\x"` bytea hex) are byte-for-byte identical to pgjdbc.
