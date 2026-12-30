/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.PGConnection
import org.postgresql.fastpath.Fastpath
import org.postgresql.jdbc.{FieldMetadata, TimestampUtils}
import org.postgresql.util.LruCache
import org.postgresql.xml.PGXmlFactoryFactory

import java.sql.{Connection, ResultSet, SQLException}
import java.util.TimerTask
import java.util.logging.Logger

/** Driver-internal connection interface. Application code should not use this
  * interface.
  */
trait BaseConnection extends PGConnection with Connection {
  @throws[SQLException]
  def cancelQuery(): Unit

  @throws[SQLException]
  def execSQLQuery(s: String): ResultSet

  @throws[SQLException]
  def execSQLQuery(
      s: String,
      resultSetType: Int,
      resultSetConcurrency: Int
  ): ResultSet

  @throws[SQLException]
  def execSQLUpdate(s: String): Unit

  def getQueryExecutor(): QueryExecutor

  def getReplicationProtocol(): ReplicationProtocol

  @throws[SQLException]
  def getObject(
      `type`: String,
      value: String | Null,
      byteValue: Array[Byte] | Null
  ): AnyRef

  @throws[SQLException]
  def getEncoding(): Encoding

  def getTypeInfo(): TypeInfo

  def haveMinimumServerVersion(ver: Int): Boolean

  def haveMinimumServerVersion(ver: Version): Boolean

  @throws[SQLException]
  def encodeString(str: String | Null): Array[Byte] | Null

  @throws[SQLException]
  def escapeString(str: String): String

  def getStandardConformingStrings(): Boolean

  @deprecated("", "")
  def getTimestampUtils(): TimestampUtils

  def getLogger(): Logger

  def getStringVarcharFlag(): Boolean

  def getTransactionState(): TransactionState

  def binaryTransferSend(oid: Int): Boolean

  def isColumnSanitiserDisabled(): Boolean

  def addTimerTask(timerTask: TimerTask, milliSeconds: Long): Unit

  def purgeTimerTasks(): Unit

  def getFieldMetadataCache(): LruCache[FieldMetadata.Key, FieldMetadata]

  @throws[SQLException]
  def createQuery(
      sql: String,
      escapeProcessing: Boolean,
      isParameterized: Boolean,
      columnNames: String*
  ): CachedQuery

  def setFlushCacheOnDeallocate(flushCacheOnDeallocate: Boolean): Unit

  def hintReadOnly(): Boolean

  @throws[SQLException]
  def getXmlFactoryFactory(): PGXmlFactoryFactory

  def getLogServerErrorDetail(): Boolean

  def getConvertBooleanToNumeric(): Boolean

  @throws[SQLException]
  def getFastpathAPI(): Fastpath
}
