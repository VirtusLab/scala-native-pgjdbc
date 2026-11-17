# Java arrays on Scala Native: findings and the design for the arrays slice

Status: **implemented in Slice 6** (2026-11-17); research and design from 2026-11-16, end of Slice 2.
Audience: whoever implements the arrays slice (`PgArray`, `ArrayEncoding`, `ArrayDecoding`, the array
paths of `PgPreparedStatement` and `PgConnection`). Read this before touching those files. A lot of user
code reaches this path (every `setObject` with a Java array, every `createArrayOf`), so the goal is the
best possible behaviour, not a quick fix.

Evidence lives next to this file, in `docs/arrays/`:

| File | What it is |
|---|---|
| `JvmArrayProbe.sc` | scala-cli script that runs real **pgjdbc 42.7.10 on the JVM** against the docker PostgreSQL |
| `jvm-array-probe.txt` | its output (1488 lines) |
| `NativeArrayProbe.scala` | the same experiment through **our driver on Scala Native** (copy into a test dir to run) |
| `native-array-probe.txt` | its output (634 lines), taken on the Slice 2 code |

Both probes use the same database, the same 16 SQL contexts (C1-C16 below) and both query modes
(`extended`, the default, and `preferQueryMode=simple`).

---

## 1. Summary

- On Scala Native every reference array (`String[]`, `Integer[]`, `Object[]`, every `T[][]`) is the
  same class, `scala.scalanative.runtime.ObjectArray`, and reports `getComponentType() == Object`.
  One-dimensional primitive arrays (`int[]`, `byte[]`, ...) keep their type.
- pgjdbc chooses how to send a Java array from its **element class** (`getComponentType`). On Native
  that information is gone, so the port, which is 1:1, currently treats every reference array like a JVM
  `Object[]`, and **`setObject(i, javaArray)` fails for every reference array** (SQLState 07006). This is the
  same error pgjdbc gives on the JVM for an `Object[]`. `createArrayOf(typeName, arr)` works, as text.
- Everything that chooses an encoder is **internal** (`ArrayEncoding` is package-private in pgjdbc,
  `getArrayType`/`setObjectArray` are private). No public signature needs to change. The fix is a
  different way of computing "the element class" inside those internals.
- **The design (section 6):**
  - When the platform erases element types, infer the element class from the elements themselves. It is
    computed as the least common superclass of the runtime classes of the non-null leaves, with nested
    arrays giving the dimensions.
  - Then feed that class into pgjdbc's unchanged selection logic.
  - For an array with no non-null leaf (empty or all-null), bind an **untyped literal** (`Oid.UNSPECIFIED`),
    which is exactly what pgjdbc itself sends for arrays in simple query mode. When the array has zero
    elements in total, send it as `'{}'`.
- **Result:**
  - Identical to pgjdbc for every typed, homogeneous array.
  - Better than pgjdbc for arrays declared with a wider type than their contents (`Object[]` holding
    Strings, `Number[]` holding Integers).
  - For empty and all-null arrays, 12 of 16 contexts work. pgjdbc gets 8 for an empty `String[]` and 14 for
    an empty `Integer[]`; our failures are the same 4 as pgjdbc's in simple mode.
  - Unfixable from the driver: reflection on decoded arrays (`getClass`, `getComponentType`) and the
    ability to *reject* a generic `Object[]` the way pgjdbc does.

---

## 2. Platform facts (verified on Scala Native 0.5.12)

Measured with a probe test on Native (2026-11-16):

| Java value | `getClass.getName` | `getComponentType` |
|---|---|---|
| `int[]`, `byte[]`, other 1-D primitive arrays | `scala.scalanative.runtime.IntArray`, `ByteArray`, ... | `int`, `byte`, ... (**kept**) |
| `String[]`, `Integer[]`, `Object[]` | `scala.scalanative.runtime.ObjectArray` | `class java.lang.Object` |
| `int[][]`, `byte[][]`, `String[][]` | `scala.scalanative.runtime.ObjectArray` | `class java.lang.Object` |
| `Array.newInstance(String.class, n)`, `Array.newInstance(int.class, 2, 2)` | `ObjectArray` | `Object` |

Further facts:
- **One class for all reference arrays:** `classOf[Array[String]] eq classOf[Array[AnyRef]]` is `true`.
- **Casts between reference arrays never fail.** `(Array[Integer](1): AnyRef).asInstanceOf[Array[String]]`
  succeeds. A decoded array can therefore always be cast to whatever the user expects, and the elements
  keep their real classes.
- **`isInstanceOf` is useless for reference arrays.** `isInstanceOf[Array[String]]` is true for any
  `ObjectArray`, an `int[][]` included. For primitive arrays it is exact: `int[]` is not an
  `Array[Byte]`.
- **The cause is in the runtime, not in javalib.** nativelib's `Class.getComponentType`
  (`scala/scalanative/runtime/Class.scala`, around line 41) decides from the runtime class id alone and
  hard-codes `ObjectArray -> classOf[Object]`. `ObjectArray` (`runtime/Arrays.scala`, around line 740) is
  `final` with a private constructor and has no field for an element class. `getClass` is final on
  `Object`.
- **Available for the implementation:** `Class.isAssignableFrom`, `Class.isInstance` and
  `Class.getSuperclass` all exist on Native. The least-common-superclass rule below uses them.

Consequence: a driver cannot make a decoded `String[]` report `[Ljava.lang.String;`, and it cannot
distinguish a `String[]` from an `Object[]` holding Strings. An upstream change is being discussed
(section 9).

---

## 3. Where pgjdbc depends on array element types

Every `getComponentType` / `isArray` / `Array.newInstance` use in pgjdbc 42.7.10 main sources:

### 3.1 Encoding (Java array to PostgreSQL)

The decision point is **`ArrayEncoding.getArrayEncoder(A array)`** (`ArrayEncoding.java:1123-1165`,
package-private class). Its algorithm:

1. Take `subClazz = array.getClass().getComponentType()`; null means "not an array" and throws
   `PSQLException "Invalid elements {0}"` (`INVALID_PARAMETER_TYPE`).
2. Look `subClazz` up in `ARRAY_CLASS_TO_ENCODER`. That map holds 14 entries: `long`, `Long`, `int`,
   `Integer`, `short`, `Short`, `double`, `Double`, `float`, `Float`, `boolean`, `Boolean`, `byte[]`
   (meaning bytea elements) and `String`. A hit returns the typed encoder.
3. If there is no hit and `subClazz` is not itself an array, return `OBJECT_ARRAY` for any reference
   class and throw for a primitive (for example `char`, or `byte` for a bare `byte[]`).
4. If there is no hit and `subClazz` is an array, walk down `getComponentType()` counting dimensions until
   a class hits the map. Return `TwoDimensionPrimitiveArrayEncoder(enc)` for 2 dimensions and
   `RecursiveArrayEncoder(enc, dims)` above that. If the walk reaches a non-array reference class, wrap
   `OBJECT_ARRAY` the same way.

`OBJECT_ARRAY` (`ArrayEncoding.java:1034`):
- Its default array type OID is 0 (UNSPECIFIED) and it has no binary representation.
- `toArrayString` escapes `toString()` of each element and recurses into nested arrays with
  `getArrayEncoder(element)`.
- It throws `UnsupportedOperationException("byte[] nested inside Object[]")` for a `byte[]` element.

Callers of `getArrayEncoder`:

| Caller | Visibility | Public API that reaches it |
|---|---|---|
| `PgPreparedStatement.setObjectArray` (`:775-799`) | private | `setObject(i, x)` when `x.getClass().isArray()` (`:1078`), and `setObject(i, x, Types.ARRAY)` (`:735-746`). Also `PgResultSet.updateObject` with an array, through the update statement. |
| `PgConnection.createArrayOf(String, Object)` (`:1543`) | public method, internal use | `Connection.createArrayOf(String, Object[])` and pgjdbc's `PGConnection.createArrayOf(String, Object)`, which also takes primitive arrays |
| `PgArray.toString()` (`:439`) | public method, internal use | `java.sql.Array.toString()` of a binary-transferred array (re-encodes the decoded array) |

The second decision point is **`PgPreparedStatement.getArrayType(Class)`** (`:766-773`, private). When the
encoder has no default OID (the `OBJECT_ARRAY` family), `setObjectArray`:
- walks `getComponentType()` to the innermost element class;
- looks its **name** up in `TypeInfoCache.getJavaArrayType`. That is the `javaArrayTypeToOid` map, filled
  from the `types` table (`TypeInfoCache.java:88-115`, where a later row with the same Java class
  overwrites an earlier one): `java.math.BigDecimal -> numeric[]`, `java.sql.Date -> date[]`,
  `java.sql.Timestamp -> timestamptz[]`, `org.postgresql.util.PGobject -> json[]`,
  `org.postgresql.geometric.PGpoint -> point[]`, `[B -> bytea[]`, and so on. A `String[]` never gets
  here on the JVM: `String` is a key of `ARRAY_CLASS_TO_ENCODER`, so it gets the typed `STRING_ARRAY`
  (`varchar[]`);
- if that lookup gives UNSPECIFIED, throws `SQLFeatureNotSupportedException`;
- otherwise calls `createArrayOf(baseTypeName, in)` and `setArray`.

Any exception from `setObjectArray` is wrapped by `setObject` as **07006 "Cannot cast an instance of
{class} to type Types.ARRAY"**.

### 3.2 Decoding (PostgreSQL to Java array)

`ArrayDecoding` (package-private) builds the arrays returned by `java.sql.Array.getArray()`
(public API returning `Object`) with `java.lang.reflect.Array.newInstance(baseClazz, size)` and
`newInstance(baseClazz, int[] dims)` (`ArrayDecoding.java:102,110`). Nothing else in pgjdbc inspects
the classes of reference arrays. `PgResultSet.getObject(int, Class)` only special-cases `byte[].class`,
which is unaffected.

### 3.3 Public vs internal

Every place that *chooses* is internal: `ArrayEncoding`, `ArrayDecoding`, `getArrayType`,
`setObjectArray`. The public surface is the JDBC methods listed above, and their signatures stay. Only
the decoded array's own runtime class is visible to users, and that cannot be changed (section 2).

---

## 4. State of the port at the end of Slice 2

The port is 1:1. `ArrayEncoding.getArrayEncoder` (port `ArrayEncoding.scala`, around line 1094),
`PgPreparedStatement.getArrayType`/`setObjectArray` (around lines 1644 and 734) and
`PgConnection.createArrayOf` (around line 1525) follow pgjdbc exactly. On Native this gives:

| Public API | pgjdbc on the JVM | Port on Native today |
|---|---|---|
| `setObject(i, String[]/Integer[]/Date[]/BigDecimal[]/...)` | works (typed encoder, or OID from the element class name) | **fails, 07006**: every reference array behaves like the JVM `Object[]` |
| `setObject(i, int[][])`, `setObject(i, byte[][])` | works | **fails, 07006** |
| `setObject(i, int[])` and other 1-D primitive arrays | works | works |
| `createArrayOf("text", String[])` and other named types | binary or text | works, always text (same value) |
| `createArrayOf("bytea", byte[][])` | `BYTEA_ARRAY` | **throws `UnsupportedOperationException`** ("byte[] nested inside Object[]"); it is not an SQLException |
| `PgArray.toString()` of a binary `bytea[]` | works | **throws** the same `UnsupportedOperationException`, which escapes the `catch (SQLException)` "NULL" fallback |
| `java.sql.Array.getArray()` | `String[]`, `Integer[][]`, ... | values correct, casts work, but `getClass`/`getComponentType` report `ObjectArray`/`Object` |

Issue **ISS-259** (re-scale, `jdbc/ArrayEncoding.scala`) tracks the encoding side. No enabled suite
covers it yet: `ArrayTests` (25 tests) is not enabled, and pgjdbc's encoder unit tests are not ported.

---

## 5. Measurements: pgjdbc on the JVM vs our driver on Native

SQL contexts (temp table `arrprobe(int_arr int4[], text_arr text[], date_arr date[])`):

| | SQL | | SQL |
|---|---|---|---|
| C1 | `insert into arrprobe(int_arr) values (?)` | C9 | `select cardinality(?)` |
| C2 | `insert into arrprobe(text_arr) values (?)` | C10 | `select array_length(?, 1)` |
| C3 | `insert into arrprobe(date_arr) values (?)` | C11 | `select ?::int[]` |
| C4 | `update arrprobe set int_arr = ? where false` | C12 | `select count(*) from unnest(?)` |
| C5 | `select count(*) from arrprobe where int_arr = ?` | C13 | `select '{1}'::int[] \|\| ?` |
| C6 | `select 1 = any(?)` | C14 | `select '{1}'::int[] @> ?` |
| C7 | `select 'a' = any(?)` | C15 | `select coalesce(null::int[], ?)` |
| C8 | `select ?` (no context) | C16 | `select array_to_string(?, ',')` |

### 5.1 `createArrayOf(type, arr)` + `setArray` with empty and all-null arrays

The test covered 14 element types (`int4 int8 int2 float8 numeric bool text varchar bytea date
timestamptz uuid jsonb point`) and the shapes `{}`, `{NULL}`, `{NULL,NULL}`. On the JVM it also covered
`Object[]`, `String[]` and `Integer[]` separately.

- **Both platforms, both modes:** all cases work. The value has the requested array type and the correct
  `cardinality`/`array_ndims`, and it reads back as `Array[]`, `Array[null]` or `Array[null,null]`. There
  is no gap here. The type name carries the information Native lacks.
- **Nested arrays with zero elements (`T[1][0]`, text form `'{{}}'`):** PostgreSQL rejects the text
  `{{}}` ("malformed array literal", 22P02).
  - On the JVM this fails for every combination except the three that use a typed binary encoder:
    `Integer[1][0]` as `int4`, and `String[1][0]` as `text`/`varchar`. Those return `{}`.
  - On Native it fails for every type.
  - Sending zero-element arrays as `'{}'` fixes all types (section 6.5).
- **`{{NULL}}` (`T[1][1]` of null):** works everywhere.

### 5.2 `setObject(i, arr)` (out of 16 contexts)

The "pgjdbc" and "Native today" columns are measured. The "Native with this design" column is **derived**
from section 6, not measured: typed rows reuse pgjdbc's encoder, and the no-information rows equal the
measured untyped-literal row. The implementer must confirm it (section 7). The `int[]` entry under "Native
today" is also by construction: 1-D primitive arrays keep their component type.

| Java array | pgjdbc extended | pgjdbc simple | Native today | Native with this design |
|---|---|---|---|---|
| `Object[]` (empty, all-null, Strings, Integers, mixed) | 0 (07006) | 0 | 0 | homogeneous: as the typed array; mixed: 0, same as pgjdbc |
| `String[]{}`, `String[]{null,null}` | 8 (sent as `varchar[]`) | 12 | 0 | **12** (untyped literal) |
| `Integer[]{}`, `Integer[]{null,null}` | 14 (sent as `int4[]`) | 12 | 0 | **12** |
| `String[1][0]` / `Integer[1][0]` | 8 / 14 | 1 / 1 | 0 | **12** (`'{}'`) |
| `String[1][1]{{null}}` / `Integer[1][1]{{null}}` | 8 / 14 | 12 / 12 | 0 | 12 |
| `String[]{a,b}` | 7 | 3 | 0 | 7 (same encoder) |
| `Integer[]{1,2}`, `int[]{1,2}` | 14 | 11 / 12 | 0 / 14 | 14 |
| `int[][]{{1,2}}`, `Integer[][]{{1,2}}` | 13 | 10 / 11 | 0 | 13 |
| `byte[][]{{1}}` | 7 | 3 | 0 | 7 |
| `Long[]`, `Double[]`, `BigDecimal[]` | 12 / 12 / 12 | 12 / 4 / 3 | 0 | same as pgjdbc |
| `Boolean[]` | 7 | 12 | 0 | same as pgjdbc |
| `java.sql.Date[]`, `java.sql.Timestamp[]`, `UUID[]` | 7 / 7 / 6 | 4 / 4 / 3 | 0 | same as pgjdbc |
| `Number[]{1,2}`, `java.util.Date[]{Timestamp}` | 0 | 0 | 0 | works, as `Integer[]` / `Timestamp[]` |

Per-context detail, extended mode unless noted. A failed cell shows the SQLState; the last column counts
the contexts that worked.

| array / strategy | C1 | C2 | C3 | C4 | C5 | C6 | C7 | C8 | C9 | C10 | C11 | C12 | C13 | C14 | C15 | C16 | worked |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| pgjdbc `String[]{}` | 42804 | ok | 42804 | 42804 | 42883 | 42883 | ok | ok | ok | ok | ok | ok | 42883 | 42883 | 42846 | ok | 8 |
| pgjdbc `Integer[]{}` | ok | ok | 42804 | ok | ok | ok | 22P02 | ok | ok | ok | ok | ok | ok | ok | ok | ok | 14 |
| pgjdbc `Object[]{}` | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 07006 | 0 |
| pgjdbc simple `String[]{}` | ok | ok | ok | ok | ok | ok | ok | ok | 42804 | 42804 | ok | 42725 | ok | ok | ok | 42804 | 12 |
| pgjdbc simple `Integer[]{}` | ok | ok | ok | ok | ok | ok | ok | ok | 42804 | 42804 | ok | 42725 | ok | ok | ok | 42804 | 12 |
| Native, untyped literal `{}` | ok | ok | ok | ok | ok | ok | ok | ok | 42804 | 42804 | ok | 42725 | ok | ok | ok | 42804 | 12 |
| Native, untyped literal `{NULL,NULL}` | ok | ok | ok | ok | ok | ok | ok | ok | 42804 | 42804 | ok | 42725 | ok | ok | ok | 42804 | 12 |
| Native, `text[]` | 42804 | ok | 42804 | 42804 | 42883 | 42883 | ok | ok | ok | ok | ok | ok | 42883 | 42883 | 42846 | ok | 8 |
| Native, `int4[]` | ok | ok | 42804 | ok | ok | ok | 22P02 | ok | ok | ok | ok | ok | ok | ok | ok | ok | 14 |

Observations:
- **The untyped literal matches pgjdbc's simple mode exactly.** For empty and all-null arrays it fails in
  the same 4 contexts with the same errors.
  - pgjdbc never adds a cast to array parameters in simple mode: `SimpleParameterList.toString` casts
    only scalar OIDs. So in simple mode **every** array goes out as an untyped literal on the JVM.
  - The four failures are polymorphic functions (`cardinality`, `array_length`, `unnest`,
    `array_to_string`) where nothing else types the argument: 42804 "could not determine polymorphic
    type because input has type unknown", and 42725 "function unnest(unknown) is not unique".
- **The literal and pgjdbc extended mode each win different contexts.**
  - Against the `varchar[]` that pgjdbc sends for a `String[]`, the literal wins 8 contexts (int and date
    columns, `=`, `= ANY`, `||`, `@>`, `coalesce`) and loses the 4 polymorphic functions.
  - Against `int4[]` for an `Integer[]`, it wins C3 (date column) and C7 (`'a' = any(?)`) and loses the
    same 4.
- **No single typed choice dominates.** `int4[]` scores 14, but only because PostgreSQL has an assignment
  cast from int to text. It fails on a date column or a text comparison, and choosing it would be
  arbitrary.
- **Non-error difference in C8 (`select ?`):** pgjdbc returns a typed `java.sql.Array` (`_varchar`,
  `_int4`). The untyped literal comes back as the **text** `"{}"`. Code that reads such a value back
  without any context gets a String instead of an Array.
- **Statement reuse:** 12 executions of one statement, alternating typed arrays with the untyped literal
  across the server-prepare threshold, worked in both modes ("ok updates=111111111111").
- **`ArrayTest.testSetObjectFromJavaArray` scenario (part D of the JVM probe):**
  - With `objCopy` (an `Object[]` copy of `{"a","b","c"}`), both `setObject(.., Types.ARRAY)` and
    `setObject(..)` fail with 07006.
  - With `strArray` (the `String[]`), both succeed.
  - That holds in both modes.

---

## 6. Design for the arrays slice (normative)

### 6.1 Principles

- **On the JVM, change nothing.** The new code path is taken only when the platform erases element
  types, and that is detected at runtime, not with separate source sets:
  ```scala
  // Scala Native: reference arrays carry no element type (all are ObjectArray, component Object).
  private val referenceArrayTypesErased: Boolean =
    classOf[Array[String]].getComponentType ne classOf[String]
  ```
  This is `false` on the JVM, so pgjdbc's exact code runs there. If Scala Native ever gains typed
  reference arrays (section 9), it becomes `false` there too, and the inference switches itself off.
- **Infer from the elements, then reuse pgjdbc's selection.** The inferred class feeds the same
  `ARRAY_CLASS_TO_ENCODER` lookup, the same dimension walk and the same `getJavaArrayType` lookup.
  - Typed encoders, their binary layouts, default OIDs and text forms stay 1:1 with pgjdbc.
  - Do not add new encoders or new class-to-type mappings.
- **Mark every deviation** with `// Scala Native: <why>` and point to this document.

### 6.2 The element class of an array ("virtual component type")

Define one internal function in `ArrayEncoding`, used everywhere pgjdbc calls `getComponentType()` on a
Java array that came from the user or from `ArrayDecoding`:

```
componentTypeOf(array): Class | NoInfo | null
  c = array.getClass().getComponentType()
  if c == null                           -> null   (not an array: same as pgjdbc)
  if !referenceArrayTypesErased          -> c      (JVM: pgjdbc unchanged)
  if c is primitive                      -> c      (int[], byte[], ...: kept on Native)
  // c == Object on Native: a reference array of unknown type; derive it from the elements
  kinds = for each non-null element e:
            if e is a reference array already being scanned (a cycle) -> Object
            else if e is a reference array (ObjectArray)  -> ArrayOf(componentTypeOf(e))   (recursive)
            else if e is a primitive array           -> e.getClass()  (int[], byte[], ...: an exact class)
            else                                     -> e.getClass()
  if kinds is empty                      -> NoInfo  (empty or all-null at this level)
  combine kinds (6.3)                    -> Class | NoInfo
```

Representation: return a small internal value. Either a `java.lang.Class`, or a pair (leaf class or
`NoInfo`, number of reference-array dimensions above it). The dimension walk in `getArrayEncoder` then
iterates over this value instead of calling `getComponentType()` repeatedly.

Rules that matter:
- **`byte[]` is an element, not a dimension.** pgjdbc's map key is `byte[].class` (bytea elements), so a
  `byte[][]` is a one-dimensional array of `byte[]` elements. `ByteArray` is a distinct class on Native,
  so `e.getClass()` returns exactly `byte[].class` and the existing lookup works. Other primitive arrays
  (`int[]` inside an `ObjectArray`) are one level of dimension above a primitive leaf (`int`). That
  matches pgjdbc's walk for `int[][]`, which ends at `int.class`.
- **Every leaf must be scanned.** This is a correctness requirement, not just a heuristic.
  - The typed encoders cast each element (`INT_OBJ_ARRAY` casts to `Integer`, `STRING_ARRAY` to
    `String`). On the JVM the array type guarantees those casts succeed; on Native nothing does.
  - So an array is given a typed encoder only if **every** non-null leaf is an instance of the inferred
    class. Otherwise the user gets a `ClassCastException` from inside the encoder instead of pgjdbc's
    behaviour for a mixed `Object[]`.
  - The scan is O(number of elements), the same order as encoding itself.
- **Null rows.** A null element at an array level (a null row in a 2-D array) contributes no kind, just
  like a null leaf. The encoder then sees the null row exactly as pgjdbc's encoder would for a
  `T[][]` with a null row, so the behaviour is whatever pgjdbc does with that encoder.
- **Mixed levels.** If one level holds both arrays and non-array values (for example
  `Object[]{"a", new String[]{"b"}}`), the combination is `Object`, giving `OBJECT_ARRAY`, as in pgjdbc for
  a mixed `Object[]`.
- **Cycles.** The scan keeps the reference arrays on the current path in an identity set
  (`java.util.IdentityHashMap`-backed). A reference array that is already on the path (for example an
  `Object[]` that contains itself) contributes `Object` instead of being scanned again. A
  self-referencing `Object[]` therefore infers `Object`, gets `OBJECT_ARRAY` and `setObject` throws
  07006, as pgjdbc does for that `Object[]` on the JVM, instead of a `StackOverflowError`.

### 6.3 Combining element classes: least common superclass

For the non-null kinds at one level:
- **All `ArrayOf(x)`:** combine the inner `x` values recursively. The result is `ArrayOf(combined)`.
  `ArrayOf(NoInfo)` combines with `ArrayOf(x)` as `ArrayOf(x)`, so an empty row does not hide the type of
  the other rows.
- **All plain classes:** start with the first and, for each next class `d`, replace the current result
  `c` with `c.getSuperclass()` while `!c.isAssignableFrom(d)`. This walks the superclass chain only,
  ignoring interfaces. pgjdbc's maps are keyed by concrete classes, so an interface could never match
  anyway.
- **Anything else** (arrays mixed with non-arrays, or primitive arrays of different kinds) gives `Object`.

Why the least common superclass: it reproduces exactly what pgjdbc does when the user *declared* the
array with that type.

| Elements | Inferred | pgjdbc equivalent |
|---|---|---|
| all `String` | `String` | `String[]`: `STRING_ARRAY`, binary `varchar[]` |
| `Integer` and `Long` | `Number` | `Number[]`: not in the map, so `OBJECT_ARRAY`; `getJavaArrayType("java.lang.Number")` gives UNSPECIFIED, and `setObject` throws 07006 |
| `java.sql.Timestamp` and `java.sql.Date` | `java.util.Date` | `java.util.Date[]`: same 07006 |
| `PGpoint` and `PGbox` | `PGobject` | `PGobject[]`: `json[]` (the `PGobject` row); the server then rejects the values, as on the JVM |
| all `java.sql.Timestamp` | `Timestamp` | `Timestamp[]`: `timestamptz[]` |

### 6.4 `getArrayEncoder` and `getArrayType`

- **`ArrayEncoding.getArrayEncoder(array)`:** pgjdbc's algorithm (3.1) unchanged, except that every
  `getComponentType()` call becomes a step through `componentTypeOf`.
  - For the 1-D case, a `NoInfo` result returns `OBJECT_ARRAY`. With no non-null element, its text form
    (`{}`, `{NULL,...}`) is the same as any typed encoder's text form.
  - For nested `NoInfo` (`ArrayOf(NoInfo)`), wrap `OBJECT_ARRAY` the way pgjdbc wraps it for a
    `Object[][]`.
  - This also fixes `byte[][]` (to `BYTEA_ARRAY`) and the `PgArray.toString()` crash.
- **`PgPreparedStatement.getArrayType`:** walk the inferred chain to the leaf class, as pgjdbc walks
  `getComponentType()`. The leaf's `getName` goes to `TypeInfoCache.getJavaArrayType` unchanged.

### 6.5 Arrays with no element information

When the inferred leaf is `NoInfo` (the array, at every depth, has no non-null leaf):
- **`setObject(i, arr)` and `setObject(i, arr, Types.ARRAY)`:** in `setObjectArray`, instead of
  `getJavaArrayType` (which would yield UNSPECIFIED and throw), bind the array's text form as a string
  parameter with `Oid.UNSPECIFIED`, through the same internal call `setObject(i, string, Types.OTHER)`
  uses. That is measured as the best single strategy (12 of 16 contexts, same as pgjdbc's simple mode).
- **`createArrayOf(typeName, arr)`:** unchanged path (`OBJECT_ARRAY` text form plus the type from the
  name), apart from the zero-element normalisation below. Measured exact for all 14 types.
- **Zero elements in total** (`{}`, `{{}}`, `{{},{}}`, ...): PostgreSQL rejects `'{{}}'`, while pgjdbc's
  binary encoders turn such arrays into an empty array. Emit `{}` when the total number of leaves
  (including nulls) is 0, in two places:
  - `setObjectArray`'s `NoInfo` path, where it builds the untyped parameter;
  - `PgConnection.createArrayOf`'s text path (no binary representation), guarded by
    `referenceArrayTypesErased` so the JVM path is pgjdbc's unchanged.
  - Keep `OBJECT_ARRAY.toArrayString` itself 1:1, because pgjdbc's encoder tests compare text forms.
    Apply the normalisation only where those two paths build the value.
  - With it, `T[1][0]` works for every type in `createArrayOf` (pgjdbc: only 3 of 42 combinations) and in
    12 `setObject` contexts.
- **Delimiter:** with no type known, use `,`.
  - The only built-in type whose array delimiter is not `,` is `box` (`;`). An all-null array bound with
    no type into a `box[]` context would be parsed as one element.
  - This is a theoretical edge case. Note it in the code comment; do not special-case it.
- **Simple mode:** nothing to do. pgjdbc already sends every array untyped there.

### 6.6 Decoding

No change. `ArrayDecoding` keeps calling `Array.newInstance(baseClazz, dims)`.
- **What holds on Native:** the values are the same objects as on the JVM, and casts to the expected
  array type succeed.
- **What differs:** reflection on the decoded array object (`getClass`, `getComponentType`). That is a
  platform limitation: document it, and test the values instead (as `EnumTests` does with
  `TestUtil.NoTypedReferenceArrays`).
- **Round trips** such as `ps.setObject(1, rs.getArray(1).getArray())` work through inference.
  - A decoded empty or all-null array has no element information, so it is sent as an untyped literal.
  - On the JVM, pgjdbc would send it typed (for example `int4[]` for a decoded `Integer[0]`).

### 6.7 Resulting behaviour vs pgjdbc

- **Same as pgjdbc:** every array whose non-null elements share the declared element class. That covers
  typed arrays, nested arrays, primitive arrays, `byte[][]`, `Date[]`, `BigDecimal[]`, `UUID[]`, PG
  objects and so on. The same encoder means the same binary or text form, the same OIDs, and the same
  server errors in the same contexts.
- **Better than pgjdbc (it fails where we succeed):**
  - `Object[]` (or any wider declared type) whose elements share a mapped class, for example `Object[]`
    of Strings or `Number[]` of Integers;
  - zero-element nested arrays.
- **Different from pgjdbc:**
  - Empty and all-null reference arrays: 12 of 16 contexts instead of 8 (`String[]`) or 14 (`Integer[]`).
    The 4 polymorphic-function contexts need a cast in the SQL (`?::int[]`) or `createArrayOf` with a type
    name. In a bare `select ?` the value comes back as text.
  - `ArrayTest.testSetObjectFromJavaArray` expects the generic `Object[]` to be **rejected**. On Native it
    is indistinguishable from the `String[]` that must be accepted, so the test asserts acceptance on
    Native (with `TestUtil.isScalaNative`).
  - Reflection on decoded arrays (6.6).
- **Recommended pattern for users on Native** (exact on every platform, and the one pgjdbc's own test
  calls "the correct way"): `conn.createArrayOf("<type>", arr)` followed by `ps.setArray(i, ...)`.

### 6.8 Rejected alternatives

- **A fixed typed fallback (`text[]`, `varchar[]` or `int4[]`) for arrays with no element
  information:** measured worse or arbitrary (5.2).
- **Retrying with another type after a server error:** an error aborts the transaction in non-autocommit
  mode, it doubles round trips, and pgjdbc does nothing like it.
- **Describe first, then encode** (Parse with UNSPECIFIED, read ParameterDescription): the untyped literal
  already lets the server coerce, and in the polymorphic contexts Parse itself fails, so there is nothing
  to gain.
- **Macros or `ClassTag`s to capture static types:** users call `PreparedStatement.setObject` through the
  JDBC interface, and generic libraries call it with an already-erased type. An extension method cannot
  shadow the member `setObject(int, Object)`. Captured types would need a new, non-drop-in API. A typed
  wrapper (`PgTypedArray(arr)` carrying a `ClassTag`) remains an optional extra if users ask for it.
- **A wrapper object for decoded arrays, to fake reflection:** it breaks the `(String[]) arr.getArray()`
  cast, which is the main use, and an array-shaped wrapper is impossible (`ObjectArray` is final,
  `getClass` is final).

---

## 7. Tests for the arrays slice

- **Enable the suites:** `ArrayTests` (25 tests), `StringTypeUnspecifiedArrayTests`, and the array tests in
  `UpdateableResultTests`, `CompositeTests` and `GetObjectTests` that depend on this code.
- **Port pgjdbc's encoder unit tests:** `org/postgresql/jdbc/ArraysTest`, `AbstractArraysTest` and its 15
  typed subclasses, plus `ByteaArraysTest`. They call `ArrayEncoding.getArrayEncoder` directly.
  `ArrayEncoding` is `private[jdbc]` in the port, so those tests need package `org.postgresql.jdbc`
  (or an agreed visibility change).
  - **Check against the design:** `noByteArray` (`byte[]` throws) and `binaryNotSupported` (an empty
    `BigDecimal[]` gives `OBJECT_ARRAY`, and binary throws `SQLFeatureNotSupportedException`) hold
    unchanged.
  - The `objectArrayCopy`/`object2dArrayCopy`/`object3dArrayCopy` tests compare the text form of an
    `Object[]` copy with the typed array. They hold, because both infer the same class.
- **Add the missing `ArrayTest.testSetObjectFromJavaArray`** to `ArrayTests`. It is absent from the port.
  Assert rejection of the generic `Object[]` only when `!TestUtil.isScalaNative`, and acceptance on
  Native, with a comment pointing here.
- **Add a Native regression suite built from section 5.** Expected results:
  - **Empty and all-null `setObject`:** the C1-C16 matrix in extended and simple mode, with exactly 12
    working and the 4 polymorphic failures.
  - **Zero-element nested arrays:** `T[1][0]` with `createArrayOf` for the 14 types, and with `setObject`.
  - **Generic arrays:** `Object[]` of Strings or Integers equals the typed result; mixed `Object[]` gives
    07006.
  - **Wider element types:** `Number[]` of Integers works, while Integer and Long together give 07006.
  - **Binary encoders:** `byte[][]` via `setObject`, `createArrayOf("bytea")` and `PgArray.toString()`;
    `int[][]` and `Integer[][]` use the 2-D encoder.
  - **Statement reuse** across the prepare threshold.
- Rerun both probes (section 10) after implementing. The Native results for every typed row must equal
  the JVM rows.

---

## 8. Checklist for the implementer

1. Add `referenceArrayTypesErased` and `componentTypeOf` (with the combination rule) to
   `ArrayEncoding`, marked `// Scala Native:`.
2. Route `getArrayEncoder`'s dimension walk and `PgPreparedStatement.getArrayType` through them.
3. In `setObjectArray`, take the `NoInfo` path: an untyped literal, with `'{}'` for zero elements.
4. Keep the encoders and `OBJECT_ARRAY.toArrayString` 1:1. Apply the zero-element normalisation only in
   the `NoInfo` parameter path of `setObjectArray` and in `createArrayOf`'s text path (guarded by
   `referenceArrayTypesErased`), as described in 6.5.
5. Write a design note in the scaladoc of `componentTypeOf` that links here.
6. Resolve ISS-259 with a summary. Re-audit `ArrayEncoding`/`PgPreparedStatement` (the auditor must get
   this document).
7. Tests per section 7. Run the full Native suite.

---

## 9. Upstream: typed reference arrays in Scala Native

The project has asked a Scala Native maintainer about storing the element class in `ObjectArray`. What
it would take:
- **Storage:** a per-array element class, either a header field or distinct runtime classes per element
  type as on the JVM.
- **Allocation:** every allocation site must provide it:
  - `new Array[T]` in the compiler output;
  - `ClassTag.newArray`;
  - javalib's `java.lang.reflect.Array.newInstance`, which today builds nested arrays as plain
    `ObjectArray`s.
- **Reflection:** `Class.getComponentType` and `getName` (`[Ljava.lang.String;`) would read it.
- **Open question: casts.** Today casts between reference arrays never fail. Keeping them lax and adding
  the metadata only for reflection is the compatible option.

If it lands, `referenceArrayTypesErased` becomes `false` and the driver takes pgjdbc's exact path on
Native, with no driver change. The tests need no change either: their array-erasure gates (`EnumTests`,
`testSetObjectFromJavaArray`, `ByteaArraysTests.objectArrayWrapper`, `ArrayInferenceTests`,
`ArrayEncoderInferenceTests`) check the capability `TestUtil.referenceArrayTypesErased`
(`classOf[Array[String]].getComponentType ne classOf[String]`), not `isScalaNative`.

---

## 10. Reproducing the measurements

Both probes need the docker PostgreSQL from `docker-compose.yml` (`localhost:5432`, database `test`,
user `testuser`).

- **JVM (real pgjdbc 42.7.10; measures pgjdbc, not our driver):**
  `scala-cli run docs/arrays/JvmArrayProbe.sc -- docs/arrays/jvm-array-probe.txt`
- **Native (our driver):**
  1. Copy `docs/arrays/NativeArrayProbe.scala` to `scala-native-jdbc-postgres/src/test/scala/`.
  2. Run `sbtn "scala-native-jdbc-postgres/testOnly ArrayEmptyProbe"`.
  3. The report appears as `./array-probe.txt` in the repository root. Delete the copied test afterwards.
  - Its part A uses `select ? as x`, which has no typing context in simple mode, so part A's simple-mode
    rows all fail on `array_ndims(text)`. The JVM probe uses `?::<type>[]` and shows the real simple-mode
    values.
