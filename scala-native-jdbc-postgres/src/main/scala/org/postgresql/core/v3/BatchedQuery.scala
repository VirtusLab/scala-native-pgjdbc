/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

import org.postgresql.core.{NativeQuery, ParameterList}

/** Purpose of this object is to support batched query re write behaviour.
  * Responsibility for tracking the batch size and implement the clean up of the
  * query fragments after the batch execute is complete.
  */
class BatchedQuery private (
    query: NativeQuery,
    transferModeRegistry: TypeTransferModeRegistry,
    private val valuesBraceOpenPosition: Int,
    private val valuesBraceClosePosition: Int,
    sanitiserDisabled: Boolean,
    private val batchSize0: Int
) extends SimpleQuery(query, transferModeRegistry, sanitiserDisabled) {

  def this(
      query: NativeQuery,
      transferModeRegistry: TypeTransferModeRegistry,
      valuesBraceOpenPosition: Int,
      valuesBraceClosePosition: Int,
      sanitiserDisabled: Boolean
  ) =
    this(
      query,
      transferModeRegistry,
      valuesBraceOpenPosition,
      valuesBraceClosePosition,
      sanitiserDisabled,
      1
    )

  private var sql: String | Null = null
  private var blocks: Array[BatchedQuery | Null] | Null = null

  override def getBatchSize(): Int = batchSize0

  def deriveForMultiBatch(valueBlock: Int): BatchedQuery = {
    if (getBatchSize() != 1) {
      throw new IllegalStateException(
        "Only the original decorator can be derived."
      )
    }
    if (valueBlock == 1) return this
    val index = Integer.numberOfTrailingZeros(valueBlock) - 1
    if (valueBlock > 128 || valueBlock != (1 << (index + 1))) {
      throw new IllegalArgumentException(
        "Expected value block should be a power of 2 smaller or equal to 128. Actual block is " + valueBlock
      )
    }
    if (blocks == null) {
      blocks = new Array[BatchedQuery | Null](7)
    }
    val blks = blocks.nn
    var bq = blks(index)
    if (bq == null) {
      bq = new BatchedQuery(
        getNativeQuery(),
        null.asInstanceOf[TypeTransferModeRegistry],
        valuesBraceOpenPosition,
        valuesBraceClosePosition,
        false,
        valueBlock
      )
      // Use the copy constructor pattern: re-create from the same native query
      bq = new BatchedQuery(
        this.getNativeQuery(),
        null.asInstanceOf[TypeTransferModeRegistry],
        valuesBraceOpenPosition,
        valuesBraceClosePosition,
        false,
        valueBlock
      )
      blks(index) = bq
    }
    bq.nn
  }

  override def getNativeSql(): String = {
    val s = sql
    if (s != null) return s
    val built =
      buildNativeSql(null, DefaultSqlSerializationContext.STDSTR_IDEMPOTENT)
    sql = built
    built
  }

  private def buildNativeSql(
      params: ParameterList | Null,
      context: SqlSerializationContext
  ): String = {
    val nativeSql = super.getNativeSql()
    var batchSz = getBatchSize()
    if (batchSz < 2) return nativeSql
    if (nativeSql == null) return ""

    var valuesBlockCharCount = 0
    val bindPositions = getNativeQuery().bindPositions
    val chunkStart = new Array[Int](1 + bindPositions.length)
    val chunkEnd = new Array[Int](1 + bindPositions.length)
    chunkStart(0) = valuesBraceOpenPosition

    if (bindPositions.length == 0) {
      valuesBlockCharCount =
        valuesBraceClosePosition - valuesBraceOpenPosition + 1
      chunkEnd(0) = valuesBraceClosePosition + 1
    } else {
      chunkEnd(0) = bindPositions(0)
      valuesBlockCharCount += chunkEnd(0) - chunkStart(0)
      var i = 0
      while (i < bindPositions.length) {
        var startIndex = bindPositions(i) + 2
        val endIndex =
          if (i < bindPositions.length - 1) bindPositions(i + 1)
          else valuesBraceClosePosition + 1
        while (
          startIndex < endIndex && Character.isDigit(
            nativeSql.charAt(startIndex)
          )
        ) {
          startIndex += 1
        }
        chunkStart(i + 1) = startIndex
        chunkEnd(i + 1) = endIndex
        valuesBlockCharCount += chunkEnd(i + 1) - chunkStart(i + 1)
        i += 1
      }
    }

    var length = nativeSql.length()
    length += NativeQuery.calculateBindLength(bindPositions.length * batchSz)
    length -= NativeQuery.calculateBindLength(bindPositions.length)
    length += (valuesBlockCharCount + 1) * (batchSz - 1)

    val s = new StringBuilder(length)
    var pos: Int = 0
    if (bindPositions.length > 0 && params == null) {
      s.append(nativeSql, 0, valuesBraceClosePosition + 1)
      pos = bindPositions.length + 1
    } else {
      pos = 1
      batchSz += 1
      s.append(nativeSql, 0, valuesBraceOpenPosition)
    }

    var i = 2
    while (i <= batchSz) {
      if (i > 2 || pos != 1) {
        s.append(',')
      }
      s.append(nativeSql, chunkStart(0), chunkEnd(0))
      var j = 1
      while (j < chunkStart.length) {
        if (params == null) {
          NativeQuery.appendBindName(s, pos)
        } else {
          s.append(params.toString(pos, context))
        }
        pos += 1
        s.append(nativeSql, chunkStart(j), chunkEnd(j))
        j += 1
      }
      i += 1
    }

    s.append(nativeSql, valuesBraceClosePosition + 1, nativeSql.length())
    val result = s.toString()
    // Java assert (disabled by default, no -ea), not executed:
    // assert(
    // params != null || s.length() == length,
    // s"Predicted length != actual: $length != ${s.length()}"
    // )
    result
  }

  override def toString(
      params: ParameterList | Null,
      context: SqlSerializationContext
  ): String = {
    if (getBatchSize() < 2) return super.toString(params, context)
    buildNativeSql(params, context)
  }
}
