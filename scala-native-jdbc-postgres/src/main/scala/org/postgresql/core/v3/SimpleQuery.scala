/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core.v3

import org.postgresql.core.{
  Field,
  NativeQuery,
  Oid,
  ParameterList,
  Query,
  SqlCommand
}

import java.lang.ref.PhantomReference
import java.nio.charset.StandardCharsets
import java.util.{BitSet, Map as JMap}
import java.util.logging.{Level, Logger}

/** V3 Query implementation for a single-statement query. This also holds the
  * state of any associated server-side named statement. We use a
  * PhantomReference managed by the QueryExecutor to handle statement cleanup.
  */
class SimpleQuery(
    private val nativeQuery: NativeQuery,
    private val transferModeRegistry: TypeTransferModeRegistry | Null,
    private val sanitiserDisabled: Boolean
) extends Query {

  /** Copy constructor. */
  def this(src: SimpleQuery) =
    this(src.nativeQuery, src.transferModeRegistry, src.sanitiserDisabled)

  private var statementName: String | Null = null
  private var encodedStatementName: Array[Byte] | Null = null
  private var fields: Array[Field] | Null = null
  private var needUpdateFieldFormats0: Boolean = false
  private var hasBinaryFields0: Boolean = false
  private var portalDescribed: Boolean = false
  private var statementDescribed0: Boolean = false
  private var cleanupRef: PhantomReference[?] | Null = null
  private var preparedTypes: Array[Int] | Null = null
  private var unspecifiedParams: BitSet | Null = null
  private var deallocateEpoch: Short = 0
  private var cachedMaxResultRowSize: Integer | Null = null
  private var resultSetColumnNameIndexMap: JMap[String, Integer] | Null = null

  override def createParameterList(): ParameterList = {
    if (nativeQuery.bindPositions.length == 0) {
      return SimpleQuery.NO_PARAMETERS
    }
    new SimpleParameterList(getBindCount(), transferModeRegistry)
  }

  override def toString(parameters: ParameterList | Null): String =
    toString(parameters, DefaultSqlSerializationContext.STDSTR_IDEMPOTENT)

  override def toString(
      parameters: ParameterList | Null,
      context: SqlSerializationContext
  ): String =
    nativeQuery.toString(parameters, context)

  override def toString(): String = toString(null)

  override def close(): Unit = unprepare()

  override def getSubqueries(): Array[Query] | Null = null

  /** Return maximum size in bytes that each result row from this query may
    * return.
    */
  def getMaxResultRowSize(): Int = {
    val cached = cachedMaxResultRowSize
    if (cached != null) return cached.intValue()
    if (!this.statementDescribed0) {
      throw new IllegalStateException(
        "Cannot estimate result row size on a statement that is not described"
      )
    }
    var maxResultRowSize = 0
    val f = fields
    if (f != null) {
      var i = 0
      while (i < f.length) {
        val fieldLength = 0 // TODO: Field.getLength() not yet implemented
        if (fieldLength < 1 || fieldLength >= 65535) {
          maxResultRowSize = -1
          i = f.length // break
        } else {
          maxResultRowSize += fieldLength
        }
        i += 1
      }
    }
    cachedMaxResultRowSize = Integer.valueOf(maxResultRowSize)
    maxResultRowSize
  }

  override def getNativeSql(): String = nativeQuery.nativeSql

  def setStatementName(statementName: String, deallocateEpoch: Short): Unit = {
    assert(statementName != null, "statement name should not be null")
    this.statementName = statementName
    this.encodedStatementName = statementName.getBytes(StandardCharsets.UTF_8)
    this.deallocateEpoch = deallocateEpoch
  }

  def setPrepareTypes(paramTypes: Array[Int]): Unit = {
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

    if (this.preparedTypes == null) {
      this.preparedTypes = paramTypes.clone()
      return
    }
    System.arraycopy(paramTypes, 0, this.preparedTypes, 0, paramTypes.length)
  }

  def getPrepareTypes(): Array[Int] | Null = preparedTypes

  def getStatementName(): String | Null = statementName

  def isPreparedFor(paramTypes: Array[Int], deallocateEpoch: Short): Boolean = {
    if (statementName == null || preparedTypes == null) return false
    if (this.deallocateEpoch != deallocateEpoch) return false

    val pt = preparedTypes.nn
    assert(
      paramTypes.length == pt.length,
      s"paramTypes:${paramTypes.length} preparedTypes:${pt.length}"
    )

    val unspecified = this.unspecifiedParams
    var i = 0
    while (i < paramTypes.length) {
      val paramType = paramTypes(i)
      val preparedType = pt(i)
      if (
        paramType != preparedType
        && (paramType != Oid.UNSPECIFIED
          || unspecified == null
          || !unspecified.get(i))
      ) {
        if (SimpleQuery.LOGGER.isLoggable(Level.FINER)) {
          SimpleQuery.LOGGER.log(
            Level.FINER,
            "Statement {0} does not match new parameter types. Will have to un-prepare it and parse once again."
              + " To avoid performance issues, use the same data type for the same bind position. Bind index (1-based) is {1},"
              + " preparedType was {2} (after describe {3}), current bind type is {4}",
            Array[AnyRef](
              statementName,
              Integer.valueOf(i + 1),
              Oid.toString(
                if (unspecified != null && unspecified.get(i)) 0
                else preparedType
              ),
              Oid.toString(preparedType),
              Oid.toString(paramType)
            )
          )
        }
        return false
      }
      i += 1
    }
    true
  }

  def hasUnresolvedTypes(): Boolean = {
    if (preparedTypes == null) return true
    this.unspecifiedParams != null && !this.unspecifiedParams.nn.isEmpty()
  }

  def getEncodedStatementName(): Array[Byte] | Null = encodedStatementName

  def setFields(fields: Array[Field] | Null): Unit = {
    this.fields = fields
    this.resultSetColumnNameIndexMap = null
    this.cachedMaxResultRowSize = null
    this.needUpdateFieldFormats0 = fields != null
    this.hasBinaryFields0 = false
  }

  def getFields(): Array[Field] | Null = fields

  def needUpdateFieldFormats(): Boolean = {
    if (needUpdateFieldFormats0) {
      needUpdateFieldFormats0 = false
      return true
    }
    false
  }

  def resetNeedUpdateFieldFormats(): Unit = {
    needUpdateFieldFormats0 = fields != null
  }

  def hasBinaryFields(): Boolean = hasBinaryFields0

  def setHasBinaryFields(hasBinaryFields: Boolean): Unit = {
    this.hasBinaryFields0 = hasBinaryFields
  }

  def isPortalDescribed(): Boolean = portalDescribed

  def setPortalDescribed(portalDescribed: Boolean): Unit = {
    this.portalDescribed = portalDescribed
    this.cachedMaxResultRowSize = null
  }

  override def isStatementDescribed(): Boolean = statementDescribed0

  def setStatementDescribed(statementDescribed: Boolean): Unit = {
    this.statementDescribed0 = statementDescribed
    this.cachedMaxResultRowSize = null
  }

  override def isEmpty(): Boolean = getNativeSql().isEmpty()

  def setCleanupRef(cleanupRef: PhantomReference[?]): Unit = {
    val oldCleanupRef = this.cleanupRef
    if (oldCleanupRef != null) {
      oldCleanupRef.clear()
      oldCleanupRef.enqueue()
    }
    this.cleanupRef = cleanupRef
  }

  def unprepare(): Unit = {
    val ref = this.cleanupRef
    if (ref != null) {
      ref.clear()
      ref.enqueue()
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
    statementDescribed0 = false
    cachedMaxResultRowSize = null
  }

  override def getBatchSize(): Int = 1

  def getNativeQuery(): NativeQuery = nativeQuery

  final def getBindCount(): Int =
    nativeQuery.bindPositions.length * getBatchSize()

  override def getResultSetColumnNameIndexMap(): JMap[String, Integer] |
    Null = {
    // TODO: PgResultSet.createColumnNameIndexMap will be available after wave 5.7
    this.resultSetColumnNameIndexMap
  }

  override def getSqlCommand(): SqlCommand | Null = nativeQuery.getCommand()
}

object SimpleQuery {
  private val LOGGER = Logger.getLogger(classOf[SimpleQuery].getName)
  val NO_PARAMETERS: SimpleParameterList = new SimpleParameterList(0, null)
}
