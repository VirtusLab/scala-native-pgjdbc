/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.PGNotification
import org.postgresql.copy.CopyOperation
import org.postgresql.core.v3.TypeTransferModeRegistry
import org.postgresql.jdbc.{
  AutoSave,
  BatchResultHandler,
  EscapeSyntaxCallMode,
  PreferQueryMode
}
import org.postgresql.util.HostSpec

import java.io.{Closeable, IOException}
import java.sql.{SQLException, SQLWarning}
import java.util.{List as JList, Map as JMap, Set as JSet, TimeZone}

trait QueryExecutor extends TypeTransferModeRegistry {

  @throws[SQLException]
  def execute(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit

  @throws[SQLException]
  def execute(
      query: Query,
      parameters: ParameterList | Null,
      handler: ResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit

  @throws[SQLException]
  def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      handler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int
  ): Unit

  @throws[SQLException]
  def execute(
      queries: Array[Query],
      parameterLists: Array[ParameterList | Null],
      handler: BatchResultHandler,
      maxRows: Int,
      fetchSize: Int,
      flags: Int,
      adaptiveFetch: Boolean
  ): Unit

  @throws[SQLException]
  def fetch(
      cursor: ResultCursor,
      handler: ResultHandler,
      fetchSize: Int,
      adaptiveFetch: Boolean
  ): Unit

  @throws[SQLException]
  def createSimpleQuery(sql: String): Query

  def isReWriteBatchedInsertsEnabled(): Boolean

  @throws[SQLException]
  def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery

  def createQueryKey(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): AnyRef

  @throws[SQLException]
  def createQueryByKey(key: AnyRef): CachedQuery

  @throws[SQLException]
  def borrowQueryByKey(key: AnyRef): CachedQuery

  @throws[SQLException]
  def borrowQuery(sql: String): CachedQuery

  @throws[SQLException]
  def borrowCallableQuery(sql: String): CachedQuery

  @throws[SQLException]
  def borrowReturningQuery(
      sql: String,
      columnNames: Array[String] | Null
  ): CachedQuery

  def releaseQuery(cachedQuery: CachedQuery): Unit

  def wrap(queries: JList[NativeQuery]): Query

  @throws[SQLException]
  def processNotifies(): Unit

  @throws[SQLException]
  def processNotifies(timeoutMillis: Int): Unit

  @deprecated("use prepared statements instead", "")
  def createFastpathParameters(count: Int): ParameterList

  @deprecated("use prepared statements instead", "")
  @throws[SQLException]
  def fastpathCall(
      fnid: Int,
      params: ParameterList,
      suppressBegin: Boolean
  ): Array[Byte] | Null

  @throws[SQLException]
  def startCopy(sql: String, suppressBegin: Boolean): CopyOperation

  def getProtocolVersion(): ProtocolVersion

  def addBinaryReceiveOid(oid: Int): Unit
  def removeBinaryReceiveOid(oid: Int): Unit
  @deprecated("", "") def getBinaryReceiveOids(): JSet[_ <: Integer]
  def setBinaryReceiveOids(useBinaryForOids: JSet[Integer]): Unit

  def addBinarySendOid(oid: Int): Unit
  def removeBinarySendOid(oid: Int): Unit
  @deprecated("", "") def getBinarySendOids(): JSet[_ <: Integer]
  def setBinarySendOids(useBinaryForOids: JSet[Integer]): Unit

  def getIntegerDateTimes(): Boolean
  def getHostSpec(): HostSpec
  def getUser(): String
  def getDatabase(): String

  @throws[SQLException]
  def sendQueryCancel(): Unit

  def getBackendPID(): Int
  def abort(): Unit
  def close(): Unit
  def getCloseAction(): Closeable
  def isClosed(): Boolean

  def getServerVersion(): String
  @throws[SQLException]
  def getNotifications(): Array[PGNotification]
  def getWarnings(): SQLWarning | Null
  def getServerVersionNum(): Int
  def getTransactionState(): TransactionState
  def getStandardConformingStrings(): Boolean
  def getQuoteReturningIdentifiers(): Boolean
  def getTimeZone(): TimeZone | Null
  def getEncoding(): Encoding
  def getApplicationName(): String
  def isColumnSanitiserDisabled(): Boolean
  def getEscapeSyntaxCallMode(): EscapeSyntaxCallMode
  def getPreferQueryMode(): PreferQueryMode
  def setPreferQueryMode(mode: PreferQueryMode): Unit
  def getAutoSave(): AutoSave
  def setAutoSave(autoSave: AutoSave): Unit
  def willHealOnRetry(e: SQLException): Boolean
  def setFlushCacheOnDeallocate(flushCacheOnDeallocate: Boolean): Unit
  def getReplicationProtocol(): ReplicationProtocol

  @throws[IOException]
  def setNetworkTimeout(milliseconds: Int): Unit
  @throws[IOException]
  def getNetworkTimeout(): Int

  def getParameterStatuses(): JMap[String, String]
  def getParameterStatus(parameterName: String): String | Null

  def getAdaptiveFetchSize(adaptiveFetch: Boolean, cursor: ResultCursor): Int
  def getAdaptiveFetch(): Boolean
  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit
  def addQueryToAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit
  def removeQueryFromAdaptiveFetchCache(
      adaptiveFetch: Boolean,
      cursor: ResultCursor
  ): Unit
}

object QueryExecutor {
  val QUERY_ONESHOT = 1
  val QUERY_NO_METADATA = 2
  val QUERY_NO_RESULTS = 4
  val QUERY_FORWARD_CURSOR = 8
  val QUERY_SUPPRESS_BEGIN = 16
  val QUERY_DESCRIBE_ONLY = 32
  val QUERY_BOTH_ROWS_AND_STATUS = 64
  @deprecated("", "") val QUERY_DISALLOW_BATCHING = 128
  val QUERY_NO_BINARY_TRANSFER = 256
  val QUERY_FORCE_DESCRIBE_PORTAL = 512
  val QUERY_EXECUTE_AS_SIMPLE = 1024
  val QUERY_READ_ONLY_HINT = 2048
  val MAX_SAVE_POINTS = 1000
}
