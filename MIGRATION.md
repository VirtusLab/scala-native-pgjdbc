# pgjdbc Scala Native Migration Plan

This project is a Scala Native reimplementation of pgjdbc using libpq bindings.
The goal is a **drop-in replacement** — same `org.postgresql.*` package, same public API,
backed by libpq instead of the Java socket-based protocol implementation.

Types are organized into waves based on the dependency DAG — each wave depends only on
types from earlier waves. Within each wave, items can be worked on in parallel.

## Architecture

```
Tests (cross-compiled, shared source)
  scala-native-jdbc-postgres-tests/src/test/scala/tests/

JVM variant → real pgjdbc (org.postgresql:postgresql:42.7.10)
  Used to validate that ported tests are correct

Native variant → our reimplementation (scala-native-jdbc-postgres)
  scala-native-jdbc-postgres/src/main/scala/
  Uses libpq bindings (sn-bindgen generated)
  Must provide org.postgresql.* types with identical public API
```

## Workflow

### For each type being ported

1. **Pick a type** from the current wave (all its dependencies must already be done)
2. **Reimplement** the type in Scala under `scala-native-jdbc-postgres/src/main/scala/org/postgresql/...`
   - Same package, same class name, same public API as pgjdbc
   - Internal implementation uses libpq instead of Java sockets/protocol parsing
3. **Enable tests** — find test suites that cover this type (listed below), remove `.ignore` from relevant test names
4. **Run JVM tests first** to confirm the tests themselves are correct:
   `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.<SuiteName>"`
5. **Run Native tests** to verify the reimplementation:
   `sbtn "scala-native-jdbc-postgres-testsNative/testOnly tests.<SuiteName>"`
6. **Fix until green on Native** — iterate on the implementation
7. **Mark done** — check off the type in this document with `[x]`

### Rules

- **NEVER modify test logic.** Tests are ported from pgjdbc and are the source of truth for behavioral compatibility. The ONLY permitted change to tests is removing `.ignore` from test name strings to enable them.
- **Port ALL tests** including those using pgjdbc-internal APIs (`PgStatement`, `PSQLState`, `SharedTimer`, `LazyCleaner`, etc.) — these internals are being reimplemented.
- A test may cover multiple types. Only enable a test when ALL types it references are implemented.
- Some tests are standalone (no cluster). Enable them once ALL types they import exist.
- Run JVM tests to validate test correctness. Run Native tests to validate the reimplementation.

### Test format

Tests use munit with `.ignore` suffix:
```scala
conn.test("some behavior".ignore) { c =>  // DISABLED — waiting for type
conn.test("some behavior") { c =>          // ENABLED — type is implemented
```

To enable: remove `.ignore` from the test name string. Nothing else changes.

---

## Wave 0 — Leaf Types (27 bridge types + small clusters)

No dependencies on other bridge types. Enums, interfaces, constants, simple utilities.

### Bridge types

- [ ] `PGNotification` — interface for async notifications
- [ ] `PGStatement` — interface extending java.sql.Statement
- [ ] `core.Encoding` — charset encoding wrapper
- [ ] `core.PgMessageType` — protocol message type constants
- [ ] `core.SqlCommand` — SQL command descriptor
- [ ] `core.TransactionState` — transaction state enum
- [ ] `core.Tuple` — row data holder (byte arrays)
- [ ] `core.Version` — version interface
- [ ] `core.v3.SqlSerializationContext` — serialization context interface
- [ ] `hostchooser.HostRequirement` — host requirement enum
- [ ] `jdbc.AutoSave` — auto-save mode enum
- [ ] `jdbc.FieldMetadata` — field metadata holder
- [ ] `jdbc.PreferQueryMode` — query mode enum
- [ ] `jdbc.ResourceLock` — reentrant lock wrapper
- [ ] `replication.LogSequenceNumber` — LSN wrapper
- [ ] `replication.fluent.logical.LogicalReplicationOptions` — replication options
- [ ] `ssl.WrappedFactory` — SSL socket factory wrapper
- [ ] `util.ByteConverter` — byte conversion utilities
- [ ] `util.ByteStreamWriter` — byte stream writer interface
- [ ] `util.DriverInfo` — driver version info
- [ ] `util.GT` — i18n message translator
- [ ] `util.HostSpec` — host:port pair
- [ ] `util.LazyCleaner` — phantom reference cleaner
- [ ] `util.PGtokenizer` — string tokenizer for PG types
- [ ] `util.PSQLState` — SQL state codes enum
- [ ] `util.internal.FileUtils` — file utilities
- [ ] `util.internal.Nullness` — null-check utilities

### Clusters unblocked

- [ ] **SqlCommandType + tests** — `core.SqlCommandType` → Tests: `CompositeQueryParseTests`, `SqlCommandParseTests`
- [ ] **GSSOutputStream + internal utils** — `gss.GSSOutputStream`, `util.internal.PgBufferedOutputStream`, `util.internal.SourceStreamIOException`
- [ ] **JavaVersion** — `core.JavaVersion` → Tests: `JavaVersionTests`
- [ ] **FixedLengthOutputStream** — `core.FixedLengthOutputStream` → Tests: `FixedLengthOutputStreamTests`
- [ ] **PoolingDataSource** — `jdbc2.optional.PoolingDataSource` → Tests: `PoolingDataSourceTests`
- [ ] **Notification** — `core.Notification` → Tests: `NotifyTests`

### Singleton tests unblocked at Wave 0

These tests only reference bridge types from Wave 0 (and JDK types). Enable once their referenced types are done. **Check each test's imports** — a test can only be enabled when ALL types it imports are implemented:

`ClientInfoTests`, `SimpleJdbc42Tests`, `TypesTests`, `SetObject310Tests`, `DatabaseMetaDataCacheTests`,
`UpdateableResultTests`, `NetworkTimeoutTests`, `BinaryStreamTests`, `GeneratedKeysTests`,
`ColumnSanitiserDisabledTests`, `SmokeTest`, `DriverTests`, `XmlTests`, `Jdbc3SavepointTests`,
`LoginTimeoutTests`, `DatabaseMetaDataTests`, `NumericTransfer2Tests`, `ResultSetTests`,
`QueryExecutorTests`, `CharacterStreamTests`, `DatabaseMetaDataTransactionIsolationTests`,
`JsonbTests`, `GetObject310InfinityTests`, `DatabaseMetaDataHideUnprivilegedObjectsTests`,
`ServerCursorTests`, `TimestampUtilsTests`, `LargeCountJdbc42Tests`, `RefCursorTests`,
`Jdbc3CallableStatementTests`, `SendRecvBufferSizeTests`, `ConnectTimeoutTests`, `OptionsPropertyTests`,
`DateStyleTests`, `TimezoneTests`, `TimeTests`, `PreparedStatement64KBindsTests`,
`ReplaceProcessingTests`, `TypeCacheDLLStressTests`, `NumericTransferTests`, `SchemaTests`,
`DatabaseEncodingTests`, `BlobTransactionTests`, `SetObject310InfinityTests`,
`DatabaseMetaDataPropertiesTests`, `BatchFailureTests`, `BaseTest`, `PreparedStatementTests`,
`ConcurrentStatementFetchTests`, `CompositeTests`, `CloseOnCompletionTests`, `MiscTests`,
`OuterJoinSyntaxTests`, `BatchExecuteTests`, `QuotationTests`, `UpsertTests`,
`BatchedInsertReWriteEnabledTests`, `ColumnSanitiserEnabledTests`, `ResultSetRefreshTests`,
`ParameterMetaDataTests`, `IsValidTests`, `TestReturningTests`, `UUIDTests`, `CursorFetchTests`,
`TimestampTests`, `TimezoneCachingTests`, `StringTypeParameterTests`, `RefCursorFetchTests`,
`GetObject310Tests`, `Jdbc3BlobTests`, `SearchPathLookupTests`, `EncodingTests`,
`BaseDataSourceFailoverUrlsTests`, `BlobTests`, `ConnectionTests`, `EnumTests`, `DateTests`,
`ConnectionValidTimeoutTests`, `JBuilderTests`, `AbortTests`, `ServerPreparedStmtTests`,
`TestUtil`, `CleanupSavepointsWithFastpathTests`, `LogServerMessagePropertyTests`,
`StrangeProxyServer`, `SocketTimeoutTests`, `AutoRollbackTests`, `ParameterStatusTests`,
`CustomizeDefaultFetchSizeTests`, `ServerErrorTests`, `CallableStmtTests`,
`NativeQueryBindLengthTests`, `AdaptiveFetchSizeTests`, `ClientEncodingTests`,
`Jdbc42CallableStatementTests`

---

## Wave 1 — First Dependencies (5 bridge types)

### Bridge types

- [ ] `core.ServerVersion` — depends on: `core.Version`
- [ ] `replication.PGReplicationStream` — depends on: `replication.LogSequenceNumber`, `replication.fluent.logical.LogicalReplicationOptions`
- [ ] `util.PGbytea` — depends on: `core.v3.SqlSerializationContext`, `util.ByteStreamWriter`, `util.GT`
- [ ] `util.PGobject` — depends on: `util.internal.Nullness`
- [ ] `util.ServerErrorMessage` — depends on: `util.GT`

### Clusters unblocked

- [ ] `core.TypeInfo` (interface)
- [ ] `util.PSQLException`

---

## Wave 2 — Error Handling + Type System (3 bridge types)

### Bridge types

- [ ] `core.ReplicationProtocol` — depends on: `replication.PGReplicationStream`
- [ ] `core.TypeInfo` — depends on: `util.PGobject`
- [ ] `util.PSQLException` — depends on: `util.PSQLState`, `util.ServerErrorMessage`

### Clusters unblocked

- [ ] **SharedTimer + cleaners** — `util.LazyCleanerImpl`, `util.SharedTimer`, `util.StreamWrapper`, `util.TempFileHolder` → Tests: `StatementTests`
- [ ] **PGpoint** — `geometric.PGpoint`

---

## Wave 3 — Core Utilities (3 bridge types)

### Bridge types

- [ ] `core.ProtocolVersion` — depends on: `util.GT`, `util.PSQLException`, `util.PSQLState`
- [ ] `core.Utils` — depends on: `core.ServerVersion`, `util.GT`, `util.PGbytea`, `util.PSQLException`, `util.PSQLState`
- [ ] `geometric.PGpoint` — depends on: `util.ByteConverter`, `util.GT`, `util.PGobject`, `util.PGtokenizer`, `util.PSQLException`, `util.PSQLState`

### Clusters unblocked

- [ ] `core.PGStream`

---

## Wave 4 — Stream Layer (1 bridge type)

### Bridge types

- [ ] `core.PGStream` — depends on: `core.Encoding`, `core.ProtocolVersion`, `core.Tuple`, `util.ByteStreamWriter`, `util.GT`, `util.HostSpec`, `util.PSQLException`, `util.PSQLState`

> **Note on PGStream:** In pgjdbc this is the raw TCP socket + protocol framing layer. In our reimplementation this will likely be a thin wrapper or stub since libpq handles the wire protocol. The API surface must still exist because other types reference it.

---

## Wave 5 — The Core JDBC Implementation

30 mutually-dependent bridge types that form the heart of the driver. Broken into sub-waves.

**Strategy:** Interfaces first (define contracts, no impl needed), then data classes, then the big implementations. Many interfaces will be thin in our reimplementation since libpq handles protocol details.

### Sub-wave 5.0 — Query Model (3 types)

`Query` and `ParameterList` are mutually dependent interfaces — implement both together.

- [ ] `core.Query` — [INTERFACE]
- [ ] `core.ParameterList` — [INTERFACE]
- [ ] `core.CachedQuery` — [CLASS] cached query holder

### Sub-wave 5.1 — Native Query (1 type)

- [ ] `core.NativeQuery` — [CLASS] parsed SQL representation

### Sub-wave 5.2 — SQL Parser (1 type)

- [ ] `core.Parser` — [CLASS] SQL parser

### Sub-wave 5.3 — Core Interfaces (7 types)

All interfaces and enums — define contracts, no implementation logic.

- [ ] `PGProperty` — [ENUM] connection properties
- [ ] `copy.CopyIn` — [INTERFACE]
- [ ] `copy.CopyOperation` — [INTERFACE]
- [ ] `copy.CopyOut` — [INTERFACE]
- [ ] `core.BaseConnection` — [INTERFACE] internal connection API
- [ ] `core.QueryExecutor` — [INTERFACE] query execution engine
- [ ] `core.ResultCursor` — [INTERFACE] result cursor

Clusters unblocked: `PGEnvironment` + url resolvers, `Provider` + timezone, `Fastpath`, `AdaptiveFetch`

### Sub-wave 5.4 — More Interfaces + DataSource (4 types)

- [ ] `PGConnection` — [INTERFACE] public connection API
- [ ] `core.BaseStatement` — [INTERFACE] internal statement API
- [ ] `ds.common.BaseDataSource` — [ABSTRACT]
- [ ] `ds.PGConnectionPoolDataSource` — [CLASS]

Clusters unblocked: `ConnectionPool` → Tests: `ConnectionPoolTests`; `PGCopyInputStream` → Tests: `PGCopyInputStreamTests`

### Sub-wave 5.5 — Field + Oid + Timestamps (3 types)

`Field` and `Oid` are mutually dependent — implement together.

- [ ] `core.Field` — [CLASS] column field descriptor
- [ ] `core.Oid` — [CLASS] PostgreSQL OID constants
- [ ] `jdbc.TimestampUtils` — [CLASS] timestamp parsing/formatting

Clusters unblocked: `ResultHandler` + `ResultHandlerDelegate`

### Sub-wave 5.6 — Result Handler (1 type)

- [ ] `core.ResultHandlerBase` — [CLASS]

### Sub-wave 5.7 — The Engine (5 types)

The query execution engine. In pgjdbc this does the v3 protocol; in our reimplementation this will delegate to libpq.

- [ ] `core.v3.QueryExecutorImpl` — [CLASS] the biggest class — wraps libpq query execution
- [ ] `core.v3.SimpleParameterList` — [CLASS] parameter binding
- [ ] `jdbc.PgArray` — [CLASS] array type support
- [ ] `largeobject.LargeObject` — [CLASS] large object (wraps `lo_*` libpq functions)
- [ ] `largeobject.LargeObjectManager` — [CLASS]

Clusters unblocked:
- **Connection Factory + SSL + GSS (50 types, 8 tests)** — `core.ConnectionFactory`, `core.v3.ConnectionFactoryImpl`, `ssl.*`, `gss.*`, `hostchooser.*` → Tests: `BaseDataSourceTests`, `SslTests`, `CommonNameVerifierTests`, `PEMKeyManagerTests`, `PKCS12KeyManagerTests`, `PKCS12KeyTests`, `SingleCertValidatingFactoryTests`, `LibPQFactoryHostNameTests`
- **Copy + Replication (36 types, 2 tests)** — `copy.CopyManager`, `replication.*` → Tests: `CopyTests`, `CopyLargeFileTests`
- **LargeObject I/O** — `largeobject.BlobInputStream`, `largeobject.BlobOutputStream`

### Sub-wave 5.8 — The Big Four + Driver (5 types)

The main JDBC implementation classes. These are the largest and most complex.

- [ ] `jdbc.PgConnection` — [CLASS] Connection impl — wraps a libpq `PGconn`
- [ ] `jdbc.PgStatement` — [CLASS] Statement impl
- [ ] `jdbc.PgResultSet` — [CLASS] ResultSet impl — wraps libpq `PGresult`
- [ ] `core.v3.SimpleQuery` — [CLASS]
- [ ] `Driver` — [CLASS] JDBC driver entry point

Clusters unblocked — EVERYTHING ELSE:
- **Array/Geometric/Types (48 types, 11 tests)** — `geometric.*`, `jdbc.ArrayDecoding/Encoding`, `jdbc.PgPreparedStatement`, `jdbc.PgCallableStatement`, `util.PGInterval/PGTime/PGTimestamp`, `xml.*` → Tests: `ArrayTests`, `GeometricTests`, `GetObjectTests`, `GetXXXTests`, `IntervalTests`, `PGObjectGetTests`, `PGObjectSetTests`, `PGTimeTests`, `PGTimestampTests`, `CustomTypeWithBinaryTransferTests`, `StringTypeUnspecifiedArrayTests`
- **Query Execution Infrastructure (26 types, 5 tests)** — `core.QueryExecutorBase`, `jdbc.PgDatabaseMetaData`, `jdbc.TypeInfoCache`, `jdbc.EscapedFunctions*` → Tests: `BinaryTests`, `EscapeSyntaxCallModeTests`, `ProcedureTransactionTests`, `ResultSetMetaDataTests`, `UtilTests`
- **DataSource + XA (19 types, 6 tests)** — `ds.PGSimpleDataSource`, `xa.*` → Tests: `PGPropertyTests`, `SimpleDataSourceTests`, `SimpleDataSourceWithSetURLTests`, `SimpleDataSourceWithUrlTests`, `CaseOptimiserDataSourceTests`, `WrapperTests`
- **Blob/Clob** — `jdbc.AbstractBlobClob`, `jdbc.PgBlob`, `jdbc.PgClob`

---

## Summary

| Wave | Types | Tests Unblocked | Description |
|------|-------|-----------------|-------------|
| 0 | 27 bridge + ~24 cluster | ~100 singleton | Leaf types: enums, interfaces, constants |
| 1 | 5 bridge + 2 cluster | 0 | ServerVersion, PGobject, PGbytea, ServerErrorMessage |
| 2 | 3 bridge + 5 cluster | 1 (StatementTests) | PSQLException, TypeInfo, ReplicationProtocol |
| 3 | 3 bridge + 1 cluster | 0 | ProtocolVersion, Utils, PGpoint |
| 4 | 1 bridge | 0 | PGStream (stub for libpq) |
| 5.0–5.2 | 5 | 0 | Query model + parser |
| 5.3–5.4 | 11 | 2 | Core interfaces + DataSource |
| 5.5–5.6 | 4 | 0 | Field, Oid, TimestampUtils, ResultHandlerBase |
| 5.7 | 5 + clusters | 10 | QueryExecutorImpl + SSL/Copy/Replication clusters |
| 5.8 | 5 + clusters | 22 | PgConnection/Statement/ResultSet + everything else |
| **Total** | **292 types** | **135 tests** | |

---

## Generated By

Scripts: `depgraph.sc`, `type-tests.sc`, `clusters.sc`, `migration-plan.sc`, `wave5-breakdown.sc`
Data: `pgjdbc-deps.dot`, `type-tests.json`, `clusters.json`, `migration-plan.json`, `bridge-types.lst`
