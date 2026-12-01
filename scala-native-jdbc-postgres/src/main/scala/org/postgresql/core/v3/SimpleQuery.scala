/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.{
  Field,
  NativeQuery,
  Oid,
  ParameterList,
  Query,
  SqlCommand
}
import org.postgresql.jdbc.PgResultSet

import java.lang.ref.WeakReference
import java.nio.charset.StandardCharsets
import java.util.{BitSet, Map as JMap}
import java.util.logging.{Level, Logger}

/** V3 Query implementation for a single-statement query. This also holds the
  * state of any associated server-side named statement. We use a
  * PhantomReference managed by the QueryExecutor to handle statement cleanup.
  *
  * @author
  *   Oliver Jowett (oliver@opencloud.com)
  */
private[v3] class SimpleQuery private[v3] (
    private val nativeQuery: NativeQuery,
    private val transferModeRegistry: TypeTransferModeRegistry | Null,
    private val sanitiserDisabled: Boolean
) extends Query {
  import SimpleQuery.{LOGGER, NO_PARAMETERS}

  private[v3] def this(src: SimpleQuery) =
    this(src.nativeQuery, src.transferModeRegistry, src.sanitiserDisabled)

  private var statementName: String | Null = null
  private var encodedStatementName: Array[Byte] | Null = null

  /** The stored fields from previous execution or describe of a prepared
    * statement. Always null for non-prepared statements.
    */
  private var fields: Array[Field] | Null = null
  // pgjdbc field `needUpdateFieldFormats` (renamed: a Scala class cannot have a
  // field and a method with the same name)
  private var needUpdateFieldFormatsFlag: Boolean = false
  // pgjdbc field `hasBinaryFields`
  private var hasBinaryFieldsFlag: Boolean = false
  private var portalDescribed: Boolean = false
  // pgjdbc field `statementDescribed`
  private var statementDescribedFlag: Boolean = false
  // Scala Native: WeakReference instead of pgjdbc's PhantomReference, which the 0.5.x
  // javalib never enqueues (see QueryExecutorImpl.CleanupReference).
  // TODO: fix upstream when proven correct
  private var cleanupRef: WeakReference[?] | Null = null
  private var preparedTypes: Array[Int] | Null = null
  private var unspecifiedParams: BitSet | Null = null
  private var deallocateEpoch: Short = 0

  private var cachedMaxResultRowSize: Integer | Null = null

  private var resultSetColumnNameIndexMap: JMap[String, Integer] | Null = null

  override def createParameterList(): ParameterList = {
    if (nativeQuery.bindPositions.length == 0) {
      NO_PARAMETERS
    } else {
      new SimpleParameterList(getBindCount(), transferModeRegistry)
    }
  }

  override def toString(parameters: ParameterList | Null): String =
    toString(parameters, DefaultSqlSerializationContext.STDSTR_IDEMPOTENT)

  override def toString(
      parameters: ParameterList | Null,
      context: SqlSerializationContext
  ): String =
    nativeQuery.toString(parameters, context)

  override def toString(): String = toString(null)

  override def close(): Unit = {
    unprepare()
  }

  // pgjdbc declares the covariant return type `SimpleQuery @Nullable []`; Scala
  // arrays are invariant, so the Query trait's `Array[Query] | Null` is kept.
  override def getSubqueries(): Array[Query] | Null = null

  /** Return maximum size in bytes that each result row from this query may
    * return. Mainly used for batches that return results.
    *
    * Results are cached until/unless the query is re-described.
    *
    * @return
    *   Max size of result data in bytes according to returned fields, 0 if no
    *   results, -1 if result is unbounded.
    * @throws IllegalStateException
    *   if the query is not described
    */
  def getMaxResultRowSize(): Int = {
    val cached = cachedMaxResultRowSize
    if (cached != null) {
      cached.nn.intValue()
    } else {
      if (!this.statementDescribedFlag) {
        throw new IllegalStateException(
          "Cannot estimate result row size on a statement that is not described"
        )
      }
      var maxResultRowSize = 0
      val fields = this.fields
      if (fields != null) {
        val fs = fields.nn
        var i = 0
        var done = false
        while (!done && i < fs.length) {
          val f = fs(i)
          val fieldLength = f.getLength()
          if (fieldLength < 1 || fieldLength >= 65535) {
            /*
             * Field length unknown or large; we can't make any safe estimates about the result size,
             * so we have to fall back to sending queries individually.
             */
            maxResultRowSize = -1
            done = true
          } else {
            maxResultRowSize += fieldLength
            i += 1
          }
        }
      }
      cachedMaxResultRowSize = Integer.valueOf(maxResultRowSize)
      maxResultRowSize
    }
  }

  //
  // Implementation guts
  //

  override def getNativeSql(): String = nativeQuery.nativeSql

  private[v3] def setStatementName(
      statementName: String,
      deallocateEpoch: Short
  ): Unit = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(statementName != null, "statement name should not be null")
    this.statementName = statementName
    this.encodedStatementName = statementName.getBytes(StandardCharsets.UTF_8)
    this.deallocateEpoch = deallocateEpoch
  }

  private[v3] def setPrepareTypes(paramTypes: Array[Int]): Unit = {
    // Remember which parameters were unspecified since the parameters will be overridden later by
    // ParameterDescription message
    var i = 0
    while (i < paramTypes.length) {
      val paramType = paramTypes(i)
      if (paramType == Oid.UNSPECIFIED) {
        if (this.unspecifiedParams == null) {
          this.unspecifiedParams = new BitSet()
        }
        this.unspecifiedParams.nn.set(i)
      }
      i += 1
    }

    // paramTypes is changed by "describe statement" response, so we clone the array
    // However, we can reuse array if there is one
    if (this.preparedTypes == null) {
      this.preparedTypes = paramTypes.clone()
    } else {
      System.arraycopy(paramTypes, 0, this.preparedTypes, 0, paramTypes.length)
    }
  }

  private[v3] def getPrepareTypes(): Array[Int] | Null = preparedTypes

  private[v3] def getStatementName(): String | Null = statementName

  private[v3] def isPreparedFor(
      paramTypes: Array[Int],
      deallocateEpoch: Short
  ): Boolean = {
    if (statementName == null || preparedTypes == null) {
      false // Not prepared.
    } else if (this.deallocateEpoch != deallocateEpoch) {
      false
    } else {
      val preparedTypes = this.preparedTypes.nn
      // Java assert (disabled by default, no -ea), not executed:
      // assert(
      // paramTypes.length == preparedTypes.length,
      // String.format(
      // "paramTypes:%1$d preparedTypes:%2$d",
      // Integer.valueOf(paramTypes.length),
      // Integer.valueOf(preparedTypes.length)
      // )
      // )
      // Check for compatible types.
      val unspecified = this.unspecifiedParams
      var compatible = true
      var i = 0
      while (compatible && i < paramTypes.length) {
        val paramType = paramTypes(i)
        // Either paramType should match prepared type
        // Or paramType==UNSPECIFIED and the prepare type was UNSPECIFIED

        // Note: preparedTypes can be updated by "statement describe"
        // 1) parse(name="S_01", sql="select ?::timestamp", types={UNSPECIFIED})
        // 2) statement describe: bind 1 type is TIMESTAMP
        // 3) SimpleQuery.preparedTypes is updated to TIMESTAMP
        // ...
        // 4.1) bind(name="S_01", ..., types={TIMESTAMP}) -> OK (since preparedTypes is equal to TIMESTAMP)
        // 4.2) bind(name="S_01", ..., types={UNSPECIFIED}) -> OK (since the query was initially parsed with UNSPECIFIED)
        // 4.3) bind(name="S_01", ..., types={DATE}) -> KO, unprepare and parse required

        val preparedType = preparedTypes(i)
        if (
          paramType != preparedType
          && (paramType != Oid.UNSPECIFIED
            || unspecified == null
            || !unspecified.nn.get(i))
        ) {
          if (LOGGER.isLoggable(Level.FINER)) {
            LOGGER.log(
              Level.FINER,
              "Statement {0} does not match new parameter types. Will have to un-prepare it and parse once again."
                + " To avoid performance issues, use the same data type for the same bind position. Bind index (1-based) is {1},"
                + " preparedType was {2} (after describe {3}), current bind type is {4}",
              Array[AnyRef](
                statementName,
                Integer.valueOf(i + 1),
                Oid.toString(
                  if (unspecified != null && unspecified.nn.get(i)) 0
                  else preparedType
                ),
                Oid.toString(preparedType),
                Oid.toString(paramType)
              )
            )
          }
          compatible = false
        }
        i += 1
      }
      compatible
    }
  }

  private[v3] def hasUnresolvedTypes(): Boolean = {
    if (preparedTypes == null) {
      true
    } else {
      this.unspecifiedParams != null && !this.unspecifiedParams.nn.isEmpty()
    }
  }

  private[v3] def getEncodedStatementName(): Array[Byte] | Null =
    encodedStatementName

  /** Sets the fields that this query will return.
    *
    * @param fields
    *   The fields that this query will return.
    */
  private[v3] def setFields(fields: Array[Field] | Null): Unit = {
    this.fields = fields
    this.resultSetColumnNameIndexMap = null
    this.cachedMaxResultRowSize = null
    this.needUpdateFieldFormatsFlag = fields != null
    this.hasBinaryFieldsFlag = false // just in case
  }

  /** Returns the fields that this query will return. If the result set fields
    * are not known returns null.
    *
    * @return
    *   the fields that this query will return.
    */
  private[v3] def getFields(): Array[Field] | Null = fields

  /** Returns true if current query needs field formats be adjusted as per
    * connection configuration. Subsequent invocations would return `false`. The
    * idea is to perform adjustments only once, not for each
    * `QueryExecutorImpl#sendBind(SimpleQuery, SimpleParameterList, Portal,
    * boolean)`.
    *
    * @return
    *   true if current query needs field formats be adjusted as per connection
    *   configuration
    */
  private[v3] def needUpdateFieldFormats(): Boolean = {
    if (needUpdateFieldFormatsFlag) {
      needUpdateFieldFormatsFlag = false
      true
    } else {
      false
    }
  }

  def resetNeedUpdateFieldFormats(): Unit = {
    needUpdateFieldFormatsFlag = fields != null
  }

  def hasBinaryFields(): Boolean = hasBinaryFieldsFlag

  def setHasBinaryFields(hasBinaryFields: Boolean): Unit = {
    this.hasBinaryFieldsFlag = hasBinaryFields
  }

  // Have we sent a Describe Portal message for this query yet?
  private[v3] def isPortalDescribed(): Boolean = portalDescribed

  private[v3] def setPortalDescribed(portalDescribed: Boolean): Unit = {
    this.portalDescribed = portalDescribed
    this.cachedMaxResultRowSize = null
  }

  // Have we sent a Describe Statement message for this query yet?
  // Note that we might not have need to, so this may always be false.
  override def isStatementDescribed(): Boolean = statementDescribedFlag

  private[v3] def setStatementDescribed(statementDescribed: Boolean): Unit = {
    this.statementDescribedFlag = statementDescribed
    this.cachedMaxResultRowSize = null
  }

  override def isEmpty(): Boolean = getNativeSql().isEmpty()

  private[v3] def setCleanupRef(cleanupRef: WeakReference[?]): Unit = {
    val oldCleanupRef = this.cleanupRef
    if (oldCleanupRef != null) {
      oldCleanupRef.nn.clear()
      oldCleanupRef.nn.enqueue()
    }
    this.cleanupRef = cleanupRef
  }

  private[v3] def unprepare(): Unit = {
    val cleanupRef = this.cleanupRef
    if (cleanupRef != null) {
      cleanupRef.nn.clear()
      cleanupRef.nn.enqueue()
      this.cleanupRef = null
    }
    if (this.unspecifiedParams != null) {
      this.unspecifiedParams.nn.clear()
    }

    statementName = null
    encodedStatementName = null
    fields = null
    this.resultSetColumnNameIndexMap = null
    portalDescribed = false
    statementDescribedFlag = false
    cachedMaxResultRowSize = null
  }

  override def getBatchSize(): Int = 1

  private[v3] def getNativeQuery(): NativeQuery = nativeQuery

  final def getBindCount(): Int =
    nativeQuery.bindPositions.length * getBatchSize()

  override def getResultSetColumnNameIndexMap(): JMap[String, Integer] |
    Null = {
    var columnPositions = this.resultSetColumnNameIndexMap
    if (columnPositions == null && fields != null) {
      columnPositions =
        PgResultSet.createColumnNameIndexMap(fields.nn, sanitiserDisabled)
      if (statementName != null) {
        // Cache column positions for server-prepared statements only
        this.resultSetColumnNameIndexMap = columnPositions
      }
    }
    columnPositions
  }

  override def getSqlCommand(): SqlCommand | Null = nativeQuery.getCommand()
}

private[v3] object SimpleQuery {
  private val LOGGER: Logger = Logger.getLogger(classOf[SimpleQuery].getName)

  private[v3] val NO_PARAMETERS: SimpleParameterList =
    new SimpleParameterList(0, null)
}
