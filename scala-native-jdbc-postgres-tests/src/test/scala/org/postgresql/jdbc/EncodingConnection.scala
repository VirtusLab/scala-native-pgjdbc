/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.jdbc

import org.postgresql.PGNotification
import org.postgresql.copy.CopyManager
import org.postgresql.core.{
  BaseConnection,
  CachedQuery,
  Encoding,
  QueryExecutor,
  ReplicationProtocol,
  TransactionState,
  TypeInfo,
  Version
}
import org.postgresql.fastpath.Fastpath
import org.postgresql.largeobject.LargeObjectManager
import org.postgresql.replication.PGReplicationConnection
import org.postgresql.util.{LruCache, PGobject}
import org.postgresql.xml.PGXmlFactoryFactory

import java.sql.{
  Blob,
  CallableStatement,
  Clob,
  DatabaseMetaData,
  NClob,
  PreparedStatement,
  ResultSet,
  SQLClientInfoException,
  SQLWarning,
  SQLXML,
  Savepoint,
  Statement,
  Struct
}
import java.util.{Map as JMap, Properties, TimerTask}
import java.util.concurrent.Executor
import java.util.logging.Logger

/** The `EncodingConnection` of pgjdbc's AbstractArraysTest: a connection stub that only knows its
  * encoding and a TypeInfoCache, enough for ArrayEncoding and PgArray to work without a server.
  * Every other method throws, as in pgjdbc.
  *
  * Members are declared without `override`, so the same class compiles against pgjdbc's
  * BaseConnection on the JVM and against the port's on Scala Native.
  */
final class EncodingConnection(encoding: Encoding) extends BaseConnection:
  private val typeInfo: TypeInfo = new TypeInfoCache(this, -1)

  private def unsupported: Nothing = throw new UnsupportedOperationException()

  def getEncoding(): Encoding = encoding
  def getTypeInfo(): TypeInfo = typeInfo

  def cancelQuery(): Unit = unsupported
  def execSQLQuery(s: String): ResultSet = unsupported
  def execSQLQuery(s: String, resultSetType: Int, resultSetConcurrency: Int): ResultSet = unsupported
  def execSQLUpdate(s: String): Unit = unsupported
  def getQueryExecutor(): QueryExecutor = unsupported
  def getReplicationProtocol(): ReplicationProtocol = unsupported
  def getObject(`type`: String, value: String, byteValue: Array[Byte]): Object = unsupported
  def haveMinimumServerVersion(ver: Int): Boolean = unsupported
  def haveMinimumServerVersion(ver: Version): Boolean = unsupported
  def encodeString(str: String): Array[Byte] = unsupported
  def escapeString(str: String): String = unsupported
  def getStandardConformingStrings(): Boolean = unsupported
  def getTimestampUtils(): TimestampUtils = unsupported
  def getLogger(): Logger = unsupported
  def getStringVarcharFlag(): Boolean = unsupported
  def getTransactionState(): TransactionState = unsupported
  def binaryTransferSend(oid: Int): Boolean = unsupported
  def isColumnSanitiserDisabled(): Boolean = unsupported
  def addTimerTask(timerTask: TimerTask, milliSeconds: Long): Unit = unsupported
  def purgeTimerTasks(): Unit = unsupported
  def getFieldMetadataCache(): LruCache[FieldMetadata.Key, FieldMetadata] = unsupported
  def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery = unsupported
  def setFlushCacheOnDeallocate(flushCacheOnDeallocate: Boolean): Unit = unsupported

  def createStatement(): Statement = unsupported
  def prepareStatement(sql: String): PreparedStatement = unsupported
  def prepareCall(sql: String): CallableStatement = unsupported
  def nativeSQL(sql: String): String = unsupported
  def setAutoCommit(autoCommit: Boolean): Unit = unsupported
  def getAutoCommit(): Boolean = unsupported
  def commit(): Unit = unsupported
  def rollback(): Unit = unsupported
  def close(): Unit = unsupported
  def isClosed(): Boolean = unsupported
  def getMetaData(): DatabaseMetaData = unsupported
  def setReadOnly(readOnly: Boolean): Unit = unsupported
  def isReadOnly(): Boolean = unsupported
  def setCatalog(catalog: String): Unit = unsupported
  def getCatalog(): String = unsupported
  def setTransactionIsolation(level: Int): Unit = unsupported
  def getTransactionIsolation(): Int = unsupported
  def getWarnings(): SQLWarning = unsupported
  def clearWarnings(): Unit = unsupported
  def createStatement(resultSetType: Int, resultSetConcurrency: Int): Statement = unsupported
  def prepareStatement(sql: String, resultSetType: Int, resultSetConcurrency: Int): PreparedStatement =
    unsupported
  def prepareCall(sql: String, resultSetType: Int, resultSetConcurrency: Int): CallableStatement = unsupported
  def getTypeMap(): JMap[String, Class[?]] = unsupported
  def setTypeMap(map: JMap[String, Class[?]]): Unit = unsupported
  def setHoldability(holdability: Int): Unit = unsupported
  def getHoldability(): Int = unsupported
  def setSavepoint(): Savepoint = unsupported
  def setSavepoint(name: String): Savepoint = unsupported
  def rollback(savepoint: Savepoint): Unit = unsupported
  def releaseSavepoint(savepoint: Savepoint): Unit = unsupported
  def createStatement(resultSetType: Int, resultSetConcurrency: Int, resultSetHoldability: Int): Statement =
    unsupported
  def prepareStatement(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): PreparedStatement = unsupported
  def prepareCall(
      sql: String,
      resultSetType: Int,
      resultSetConcurrency: Int,
      resultSetHoldability: Int
  ): CallableStatement = unsupported
  def prepareStatement(sql: String, autoGeneratedKeys: Int): PreparedStatement = unsupported
  def prepareStatement(sql: String, columnIndexes: Array[Int]): PreparedStatement = unsupported
  def prepareStatement(sql: String, columnNames: Array[String]): PreparedStatement = unsupported
  def createClob(): Clob = unsupported
  def createBlob(): Blob = unsupported
  def createNClob(): NClob = unsupported
  def createSQLXML(): SQLXML = unsupported
  def isValid(timeout: Int): Boolean = unsupported
  @throws[SQLClientInfoException]
  def setClientInfo(name: String, value: String): Unit = unsupported
  @throws[SQLClientInfoException]
  def setClientInfo(properties: Properties): Unit = unsupported
  def getClientInfo(name: String): String = unsupported
  def getClientInfo(): Properties = unsupported
  def createArrayOf(typeName: String, elements: Array[Object]): java.sql.Array = unsupported
  def createStruct(typeName: String, attributes: Array[Object]): Struct = unsupported
  def setSchema(schema: String): Unit = unsupported
  def getSchema(): String = unsupported
  def abort(executor: Executor): Unit = unsupported
  def setNetworkTimeout(executor: Executor, milliseconds: Int): Unit = unsupported
  def getNetworkTimeout(): Int = unsupported
  def unwrap[T](iface: Class[T]): T = unsupported
  def isWrapperFor(iface: Class[?]): Boolean = unsupported

  def createArrayOf(typeName: String, elements: Object): java.sql.Array = unsupported
  def getNotifications(): Array[PGNotification] = unsupported
  def getNotifications(timeoutMillis: Int): Array[PGNotification] = unsupported
  def getCopyAPI(): CopyManager = unsupported
  def getLargeObjectAPI(): LargeObjectManager = unsupported
  def getFastpathAPI(): Fastpath = unsupported
  def addDataType(`type`: String, className: String): Unit = unsupported
  def addDataType(`type`: String, klass: Class[? <: PGobject]): Unit = unsupported
  def setPrepareThreshold(threshold: Int): Unit = unsupported
  def getPrepareThreshold(): Int = unsupported
  def setDefaultFetchSize(fetchSize: Int): Unit = unsupported
  def getDefaultFetchSize(): Int = unsupported
  def setQueryTimeout(seconds: Int): Unit = unsupported
  def getQueryTimeout(): Int = unsupported
  def getBackendPID(): Int = unsupported
  def escapeIdentifier(identifier: String): String = unsupported
  def escapeLiteral(literal: String): String = unsupported
  def getPreferQueryMode(): PreferQueryMode = unsupported
  def getAutosave(): AutoSave = unsupported
  def setAutosave(autoSave: AutoSave): Unit = unsupported
  def getReplicationAPI(): PGReplicationConnection = unsupported
  def getParameterStatuses(): JMap[String, String] = unsupported
  def getParameterStatus(parameterName: String): String = unsupported
  def getXmlFactoryFactory(): PGXmlFactoryFactory = unsupported
  def hintReadOnly(): Boolean = false
  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit = unsupported
  def getAdaptiveFetch(): Boolean = unsupported
  def getLogServerErrorDetail(): Boolean = false
  def getConvertBooleanToNumeric(): Boolean = false
