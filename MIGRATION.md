# pgjdbc Scala Native Migration Plan

This project is a Scala Native port of pgjdbc.
The goal is a **drop-in replacement** — same `org.postgresql.*` package, same public API, same behavior —
produced by porting pgjdbc itself, including its own v3 wire-protocol implementation. (The earlier plan to back
the driver with libpq was abandoned in 2026-10; see `PLAN.md`.)

**Per-file status lives in re-scale, not in this document, and the porting order is defined in `PLAN.md`
Phase 5 (test-driven vertical slices).** The wave plan below is the first iteration's topological ordering. Its
dependency data is still useful for finding cycles and per-test closures, but its order and checkboxes are
superseded. For current status use:

```
re-scale db migration stats|list [--status S] [--package P]
re-scale db audit list --status major_issues
re-scale db issues list [--file PATH] [--category libpq-coupled|libpq-assumption|stub|thin-port|missing-methods|shortcut]
```

Types are organized into waves based on the dependency DAG — each wave depends only on
types from earlier waves. Within each wave, items can be worked on in parallel.

## Architecture

```
Tests (cross-compiled, shared source)
  scala-native-jdbc-postgres-tests/src/test/scala/tests/

JVM variant → real pgjdbc (org.postgresql:postgresql:42.7.10)
  Used to validate that ported tests are correct

Native variant → our port (scala-native-jdbc-postgres)
  scala-native-jdbc-postgres/src/main/scala/
  pgjdbc ported 1:1, protocol layer included (no libpq)
  Must provide org.postgresql.* types with identical public API
```

## Workflow

### For each type being ported

1. **Pick a type** from the current wave (all its dependencies must already be done)
2. **Reimplement** the type in Scala under `scala-native-jdbc-postgres/src/main/scala/org/postgresql/...`
   - Same package, same class name, same public API as pgjdbc
   - Port the implementation line for line too, including socket and protocol code; diverge only where Scala Native lacks a JDK facility
3. **Enable tests** — find test suites that cover this type (listed below), remove `.ignore` from relevant test names
4. **Run JVM tests first** to confirm the tests themselves are correct:
   `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.<SuiteName>"`
5. **Run Native tests** to verify the reimplementation:
   `sbtn "scala-native-jdbc-postgres-testsNative/testOnly tests.<SuiteName>"`
6. **Fix until green on Native** — iterate on the implementation
7. **Mark done** — check off the type in this document with `[x]`

### Rules

- **NEVER modify test logic.** Tests are ported from pgjdbc and are the source of truth for behavioral compatibility.
- **Port ALL tests** including those using pgjdbc-internal APIs (`PgStatement`, `PSQLState`, `SharedTimer`, `LazyCleaner`, etc.) — these internals are being reimplemented.
- A test file may cover multiple types. Only enable a test file when ALL types it imports are implemented.
- Some tests are standalone (no cluster). Enable them once ALL types they import exist.
- Run JVM tests to validate test correctness. Run Native tests to validate the reimplementation.

### Test file format

Test files that cannot compile on Native (because they import unimplemented types) use a `.ignored` extension instead of `.scala`. This prevents compilation errors from breaking the entire test project.

```
tests/FooTests.ignored   # DISABLED — has unimplemented imports, won't compile
tests/FooTests.scala     # ENABLED — all imports satisfied, compiles and runs
```

To enable a test file: rename `FooTests.ignored` → `FooTests.scala` once ALL `org.postgresql.*` types it imports are implemented.

Individual tests within enabled files still use munit's `.ignore` suffix for fine-grained control:
```scala
test("some behavior".ignore) { ... }  // DISABLED — waiting for something specific
test("some behavior") { ... }          // ENABLED
```

---

## Wave 0 — Leaf Types (21 bridge types + clusters)

No dependencies on other bridge types. Enums, interfaces, constants, simple utilities.

### Bridge types

- [x] `PGNotification` — interface for async notifications
- [x] `core.Encoding` — charset encoding wrapper
- [x] `core.PgMessageType` — protocol message type constants
- [x] `core.ServerVersion` — server version constants
- [x] `core.SqlCommand` — SQL command descriptor
- [x] `core.TransactionState` — transaction state enum
- [x] `core.Tuple` — row data holder (byte arrays)
- [x] `core.v3.SqlSerializationContext` — serialization context interface
- [x] `hostchooser.HostRequirement` — host requirement enum
- [x] `jdbc.AutoSave` — auto-save mode enum
- [x] `jdbc.ResourceLock` — reentrant lock wrapper
- [x] `replication.LogSequenceNumber` — LSN wrapper
- [x] `util.ByteStreamWriter` — byte stream writer interface
- [x] `util.CanEstimateSize` — size estimation interface
- [x] `util.DriverInfo` — driver version info
- [x] `util.GT` — i18n message translator
- [x] `util.HostSpec` — host:port pair
- [x] `util.LazyCleaner` — phantom reference cleaner
- [x] `util.PSQLState` — SQL state codes enum
- [x] `util.internal.Nullness` — null-check utilities
- [x] `xml.PGXmlFactoryFactory` — XML factory interface

### Clusters unblocked

- [x] **SqlCommandType + tests** — `core.SqlCommandType` → Tests: `CompositeQueryParseTests`, `SqlCommandParseTests` (tests deferred until `core.NativeQuery` [Wave 5.1] and `core.Parser` [Wave 5.3] are implemented)
- [x] **JavaVersion** — `core.JavaVersion` → Tests: `JavaVersionTests`
- [x] **FixedLengthOutputStream** — `core.FixedLengthOutputStream` → Tests: `FixedLengthOutputStreamTests`
- [x] **Notification** — `core.Notification` → Tests: `NotifyTests` (tests deferred until `PGConnection` [Wave 5.3] and `core.ServerVersion` [Wave 0] are implemented)

### Singleton tests unblocked at Wave 0

These tests only reference bridge types from Wave 0 (and JDK types). Enable once their referenced types are done. **Check each test's imports** — a test can only be enabled when ALL types it imports are implemented:

`ClientInfoTests`, `SimpleJdbc42Tests`, `TypesTests`, `SetObject310Tests`, `DatabaseMetaDataCacheTests`,
`UpdateableResultTests`, `BinaryStreamTests`, `NetworkTimeoutTests`, `ColumnSanitiserDisabledTests`,
`SmokeTest`, `DriverTests`, `XmlTests`, `Jdbc3SavepointTests`, `LoginTimeoutTests`,
`DatabaseMetaDataTests`, `NumericTransfer2Tests`, `QueryExecutorTests`, `CharacterStreamTests`,
`DatabaseMetaDataTransactionIsolationTests`, `JsonbTests`, `GetObject310InfinityTests`,
`DatabaseMetaDataHideUnprivilegedObjectsTests`, `ServerCursorTests`, `TimestampUtilsTests`,
`LargeCountJdbc42Tests`, `RefCursorTests`, `Jdbc3CallableStatementTests`, `SendRecvBufferSizeTests`,
`ConnectTimeoutTests`, `OptionsPropertyTests`, `DateStyleTests`, `TimezoneTests`,
`ReplaceProcessingTests`, `TimeTests`, `PreparedStatement64KBindsTests`, `TypeCacheDLLStressTests`,
`NumericTransferTests`, `SchemaTests`, `DatabaseEncodingTests`, `BlobTransactionTests`,
`SetObject310InfinityTests`, `DatabaseMetaDataPropertiesTests`, `BatchFailureTests`, `BaseTest`,
`ConcurrentStatementFetchTests`, `CompositeTests`, `CloseOnCompletionTests`, `MiscTests`,
`OuterJoinSyntaxTests`, `QuotationTests`, `UpsertTests`, `BatchedInsertReWriteEnabledTests`,
`ColumnSanitiserEnabledTests`, `ResultSetRefreshTests`, `ParameterMetaDataTests`, `IsValidTests`,
`TestReturningTests`, `UUIDTests`, `CursorFetchTests`, `TimezoneCachingTests`,
`StringTypeParameterTests`, `RefCursorFetchTests`, `GetObject310Tests`, `Jdbc3BlobTests`,
`SearchPathLookupTests`, `EncodingTests`, `BaseDataSourceFailoverUrlsTests`, `BlobTests`,
`ConnectionTests`, `EnumTests`, `DateTests`, `ConnectionValidTimeoutTests`, `JBuilderTests`,
`AbortTests`, `CleanupSavepointsWithFastpathTests`, `LogServerMessagePropertyTests`,
`StrangeProxyServer`, `SocketTimeoutTests`, `AutoRollbackTests`, `ParameterStatusTests`,
`CustomizeDefaultFetchSizeTests`, `ServerErrorTests`, `CallableStmtTests`,
`NativeQueryBindLengthTests`, `AdaptiveFetchSizeTests`, `ClientEncodingTests`,
`Jdbc42CallableStatementTests`

---

## Wave 1 — First Dependencies (6 bridge types)

### Bridge types

- [x] `jdbc.FieldMetadata` — depends on: `util.CanEstimateSize`
- [ ] `replication.PGReplicationStream` — depends on: `replication.LogSequenceNumber`
- [ ] `util.LruCache` — depends on: `util.CanEstimateSize`
- [ ] `util.PGbytea` — depends on: `core.v3.SqlSerializationContext`, `util.ByteStreamWriter`, `util.GT`
- [ ] `util.PGobject` — depends on: `util.internal.Nullness`
- [x] `util.ServerErrorMessage` — depends on: `util.GT`

### Clusters unblocked

- [ ] `core.TypeInfo` (interface)
- [x] `util.PSQLException`

---

## Wave 2 — Error Handling + Type System (2 bridge types)

### Bridge types

- [ ] `core.TypeInfo` — depends on: `util.PGobject`
- [x] `util.PSQLException` — depends on: `util.PSQLState`, `util.ServerErrorMessage`

### Clusters unblocked

- [ ] **SharedTimer + cleaners** — `util.LazyCleanerImpl`, `util.SharedTimer`, `util.StreamWrapper`, `util.TempFileHolder` → Tests: `StatementTests`
- [ ] **ExpressionProperties + utils** — `util.ExpressionProperties`, `util.PGPropertyMaxResultBufferParser` → Tests: `UtilTests`

---

## Wave 3 — Core Utilities (2 bridge types)

### Bridge types

- [ ] `core.ProtocolVersion` — depends on: `util.GT`, `util.PSQLException`, `util.PSQLState`
- [ ] `core.Utils` — depends on: `core.ServerVersion`, `util.GT`, `util.PGbytea`, `util.PSQLException`, `util.PSQLState`

### Clusters unblocked

- [ ] `core.PGStream`

---

## Wave 4 — Stream Layer (1 bridge type)

### Bridge types

- [ ] `core.PGStream` — depends on: `core.Encoding`, `core.ProtocolVersion`, `core.Tuple`, `util.ByteStreamWriter`, `util.GT`, `util.HostSpec`, `util.PSQLException`, `util.PSQLState`

> **Note on PGStream:** In pgjdbc this is the raw TCP socket + protocol framing layer. It is ported 1:1 on top of Scala Native's `java.net.Socket`. (The current libpq-backed version must be re-ported.)

---

## Wave 5 — The Core JDBC Implementation

32 mutually-dependent bridge types that form the heart of the driver. Broken into sub-waves.

**Strategy:** Interfaces first (define contracts, no impl needed), then data classes, then the big implementations.

### Sub-wave 5.0 — Query Model (3 types)

`Query` and `ParameterList` are mutually dependent interfaces — implement both together.

- [ ] `core.Query` — [INTERFACE]
- [ ] `core.ParameterList` — [INTERFACE]
- [ ] `core.CachedQuery` — [CLASS] cached query holder

### Sub-wave 5.1 — Native Query (1 type)

- [ ] `core.NativeQuery` — [CLASS] parsed SQL representation

### Sub-wave 5.2 — Core Interfaces (7 types)

All interfaces and enums — define contracts, no implementation logic.

- [ ] `PGProperty` — [ENUM] connection properties
- [ ] `copy.CopyIn` — [INTERFACE]
- [ ] `copy.CopyOperation` — [INTERFACE]
- [ ] `copy.CopyOut` — [INTERFACE]
- [ ] `core.BaseConnection` — [INTERFACE] internal connection API
- [ ] `core.QueryExecutor` — [INTERFACE] query execution engine
- [ ] `core.ResultCursor` — [INTERFACE] result cursor

Clusters unblocked: `PGEnvironment` + url resolvers, `Provider` + timezone, `AdaptiveFetch`, `ssl.LibPQFactory`, `jdbc.PreferQueryMode` (already implemented)

### Sub-wave 5.3 — More Interfaces + DataSource + Parser (5 types)

- [ ] `PGConnection` — [INTERFACE] public connection API
- [ ] `core.BaseStatement` — [INTERFACE] internal statement API
- [ ] `core.Parser` — [CLASS] SQL parser
- [ ] `ds.common.BaseDataSource` — [ABSTRACT]
- [ ] `ds.PGConnectionPoolDataSource` — [CLASS]

Clusters unblocked: `QueryExecutorBase` + call parse info → Tests: `EscapeSyntaxCallModeTests`, `ProcedureTransactionTests`

### Sub-wave 5.4 — Field + Oid + Timestamps (3 types)

`Field` and `Oid` are mutually dependent — implement together.

- [ ] `core.Field` — [CLASS] column field descriptor
- [ ] `core.Oid` — [CLASS] PostgreSQL OID constants
- [ ] `jdbc.TimestampUtils` — [CLASS] timestamp parsing/formatting

Clusters unblocked: `ResultHandler` + `ResultHandlerDelegate`, `util.ByteConverter` (already implemented)

### Sub-wave 5.5 — Result Handler (1 type)

- [ ] `core.ResultHandlerBase` — [CLASS]

### Sub-wave 5.6 — The Engine (5 types)

The query execution engine: pgjdbc's v3 protocol implementation, ported 1:1.

- [ ] `core.v3.QueryExecutorImpl` — [CLASS] the biggest class — v3 protocol: parse/bind/execute, batching, portals, COPY
- [ ] `core.v3.SimpleParameterList` — [CLASS] parameter binding
- [ ] `jdbc.PgArray` — [CLASS] array type support
- [ ] `largeobject.LargeObject` — [CLASS] large object (server `lo_*` functions via Fastpath)
- [ ] `largeobject.LargeObjectManager` — [CLASS]

Clusters unblocked:
- **Copy + Replication (40 types, 3 tests)** — `copy.CopyManager`, `replication.*` → Tests: `CopyTests`, `CopyLargeFileTests`, `PGCopyInputStreamTests`
- **Connection Factory + SSL + GSS (35 types, 5 tests)** — `core.ConnectionFactory`, `core.v3.ConnectionFactoryImpl`, `ssl.*`, `gss.*`, `hostchooser.*` → Tests: `BaseDataSourceTests`, `SslTests`, `CommonNameVerifierTests`, `LibPQFactoryHostNameTests`, `TestUtil`
- **LargeObject I/O** — `largeobject.BlobInputStream`, `largeobject.BlobOutputStream`
- **Fastpath** — `fastpath.Fastpath`, `fastpath.FastpathArg`

### Sub-wave 5.7 — The Big Four + Driver (5 types)

The main JDBC implementation classes. These are the largest and most complex.

- [ ] `Driver` — [CLASS] JDBC driver entry point
- [ ] `core.v3.SimpleQuery` — [CLASS]
- [ ] `jdbc.PgConnection` — [CLASS] Connection impl
- [ ] `jdbc.PgResultSet` — [CLASS] ResultSet impl
- [ ] `jdbc.PgStatement` — [CLASS] Statement impl

Clusters unblocked — EVERYTHING ELSE:
- **Array/Geometric/Types (36 types, 11 tests)** — `geometric.*`, `jdbc.ArrayDecoding/Encoding`, `jdbc.PgPreparedStatement`, `jdbc.PgCallableStatement`, `util.PGInterval/PGTime/PGTimestamp`, `xml.*` → Tests: `ArrayTests`, `GeometricTests`, `GetObjectTests`, `GetXXXTests`, `IntervalTests`, `PGObjectGetTests`, `PGObjectSetTests`, `PGTimeTests`, `PGTimestampTests`, `CustomTypeWithBinaryTransferTests`, `StringTypeUnspecifiedArrayTests`
- **Query Execution Infrastructure (28 types, 16 tests)** — `PGStatement`, `jdbc.PgDatabaseMetaData`, `jdbc.TypeInfoCache`, `jdbc.EscapedFunctions*`, `ds.*`, `xa.*` → Tests: `BatchExecuteTests`, `BinaryTests`, `CaseOptimiserDataSourceTests`, `ConnectionPoolTests`, `GeneratedKeysTests`, `PGPropertyTests`, `PoolingDataSourceTests`, `PreparedStatementTests`, `ResultSetMetaDataTests`, `ResultSetTests`, `ServerPreparedStmtTests`, `SimpleDataSourceTests`, `SimpleDataSourceWithSetURLTests`, `SimpleDataSourceWithUrlTests`, `TimestampTests`, `WrapperTests`
- **PGEnvironment + SSL key managers (15 types, 4 tests)** — `PGEnvironment`, `ssl.PEMKeyManager`, `ssl.PKCS12KeyManager`, `ssl.SingleCertValidatingFactory` → Tests: `PEMKeyManagerTests`, `PKCS12KeyManagerTests`, `PKCS12KeyTests`, `SingleCertValidatingFactoryTests`
- **Blob/Clob** — `jdbc.AbstractBlobClob`, `jdbc.PgBlob`, `jdbc.PgClob`
- **GSSOutputStream + internal utils** — `gss.GSSOutputStream`, `util.internal.PgBufferedOutputStream`, `util.internal.SourceStreamIOException`

### Already-implemented types in Wave 5

These types are listed as Wave 5 bridge or cluster types due to FQN body references discovered by the corrected dependency analysis, but were already implemented earlier:

- [x] `jdbc.PreferQueryMode` — Wave 5 bridge (already done, was previously Wave 0)
- [x] `util.ByteConverter` — Wave 5 bridge (already done, was previously Wave 0)
- [x] `util.PGtokenizer` — Wave 5 bridge (already done, was previously Wave 0)

---

## Summary

| Wave | Types | Tests Unblocked | Description |
|------|-------|-----------------|-------------|
| 0 | 21 bridge + ~4 cluster | ~87 singleton | Leaf types: enums, interfaces, constants |
| 1 | 6 bridge + 2 cluster | 0 | FieldMetadata, PGobject, PGbytea, ServerErrorMessage, LruCache |
| 2 | 2 bridge + 6 cluster | 2 (StatementTests, UtilTests) | PSQLException, TypeInfo |
| 3 | 2 bridge + 1 cluster | 0 | ProtocolVersion, Utils |
| 4 | 1 bridge | 0 | PGStream (socket + protocol framing) |
| 5.0–5.1 | 4 | 0 | Query model + NativeQuery |
| 5.2–5.3 | 12 | 2 | Core interfaces + DataSource + Parser |
| 5.4–5.5 | 4 | 0 | Field, Oid, TimestampUtils, ResultHandlerBase |
| 5.6 | 5 + clusters | 8 | QueryExecutorImpl + Copy/Replication + SSL |
| 5.7 | 5 + clusters | 31 | PgConnection/Statement/ResultSet + everything else |
| **Total** | **295 types** | **135 tests** | |

---

## Generated By

Scripts: `depgraph.sc`, `type-tests.sc`, `clusters.sc`, `migration-plan.sc`, `wave5-breakdown.sc`
Data: `pgjdbc-deps.dot`, `type-tests.json`, `clusters.json`, `migration-plan.json`, `bridge-types.lst`

---

## Maximum damage path:

  Recommended order for maximum impact:

  1. core.ServerVersion + xml.PGXmlFactoryFactory — finish Wave 0, takes minutes
  2. util.ServerErrorMessage → util.PSQLException — this is the single highest-value chain. PSQLException is a dependency of every Wave 3+ bridge type and virtually every cluster. Knocking these two out unblocks StatementTests + UtilTests (via
  Wave 2 clusters) and clears the path forward.
  3. util.PGobject → core.TypeInfo — second critical chain, PGobject is referenced by many downstream types (PGConnection, PgConnection, PgResultSet, geometric types)
  4. util.PGbytea, util.LruCache, replication.PGReplicationStream — finish Wave 1, all simple
  5. core.ProtocolVersion + core.Utils + core.PGStream — Waves 3-4, gets you to Wave 5

  Then in Wave 5, sub-waves 5.0–5.2 are 11 types that are almost all interfaces/enums — easy to port, and they unblock the heavy implementation work.
