/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.{NativeQuery, ParameterList}

/** Purpose of this object is to support batched query re write behaviour. Responsibility for
  * tracking the batch size and implement the clean up of the query fragments after the batch execute
  * is complete. Intended to be used to wrap a Query that is present in the batchStatements
  * collection.
  *
  * @author Jeremy Whiting jwhiting@redhat.com
  * @author Christopher Deckers (chrriis@gmail.com)
  */
// Scala: a class has a single super-constructor call, so both Java constructors go through this
// private primary constructor. The private copy constructor passes src's NativeQuery,
// TypeTransferModeRegistry and sanitiserDisabled, which is exactly what Java's super(src)
// (SimpleQuery(SimpleQuery)) does; SimpleQuery keeps those private, so they are kept here too.
class BatchedQuery private (
    query: NativeQuery,
    private val transferModeRegistry: TypeTransferModeRegistry | Null,
    private val valuesBraceOpenPosition: Int,
    private val valuesBraceClosePosition: Int,
    private val sanitiserDisabled: Boolean,
    private val batchSize: Int
) extends SimpleQuery(query, transferModeRegistry, sanitiserDisabled) {

  private var sql: String | Null = null
  private var blocks: Array[BatchedQuery | Null] | Null = null

  def this(
      query: NativeQuery,
      transferModeRegistry: TypeTransferModeRegistry,
      valuesBraceOpenPosition: Int,
      valuesBraceClosePosition: Int,
      sanitiserDisabled: Boolean
  ) = {
    this(
      query,
      transferModeRegistry,
      valuesBraceOpenPosition,
      valuesBraceClosePosition,
      sanitiserDisabled,
      1
    )
  }

  private def this(src: BatchedQuery, batchSize: Int) = {
    this(
      src.getNativeQuery(),
      src.transferModeRegistry,
      src.valuesBraceOpenPosition,
      src.valuesBraceClosePosition,
      src.sanitiserDisabled,
      batchSize
    )
  }

  def deriveForMultiBatch(valueBlock: Int): BatchedQuery = {
    if (getBatchSize() != 1) {
      throw new IllegalStateException("Only the original decorator can be derived.")
    }
    if (valueBlock == 1) {
      return this
    }
    val index = Integer.numberOfTrailingZeros(valueBlock) - 1
    if (valueBlock > 128 || valueBlock != (1 << (index + 1))) {
      throw new IllegalArgumentException(
        "Expected value block should be a power of 2 smaller or equal to 128. Actual block is "
          + valueBlock
      )
    }
    if (blocks == null) {
      blocks = new Array[BatchedQuery | Null](7)
    }
    val blocks0 = blocks.asInstanceOf[Array[BatchedQuery | Null]]
    var bq = blocks0(index)
    if (bq == null) {
      bq = new BatchedQuery(this, valueBlock)
      blocks0(index) = bq
    }
    bq.asInstanceOf[BatchedQuery]
  }

  override def getBatchSize(): Int = {
    batchSize
  }

  /** Method to return the sql based on number of batches. Skipping the initial
    * batch.
    */
  override def getNativeSql(): String = {
    if (sql != null) {
      return sql.asInstanceOf[String]
    }
    sql = buildNativeSql(null, DefaultSqlSerializationContext.STDSTR_IDEMPOTENT)
    sql.asInstanceOf[String]
  }

  private def buildNativeSql(params: ParameterList | Null, context: SqlSerializationContext): String = {
    var sql: String | Null = null
    // dynamically build sql with parameters for batches
    val nativeSql: String | Null = super.getNativeSql()
    var batchSize = getBatchSize()
    if (batchSize < 2) {
      sql = nativeSql
      return sql.asInstanceOf[String]
    }
    if (nativeSql == null) {
      sql = ""
      return sql.asInstanceOf[String]
    }
    var valuesBlockCharCount = 0
    // Split the values section around every dynamic parameter.
    val bindPositions = getNativeQuery().bindPositions
    val chunkStart = new Array[Int](1 + bindPositions.length)
    val chunkEnd = new Array[Int](1 + bindPositions.length)
    chunkStart(0) = valuesBraceOpenPosition
    if (bindPositions.length == 0) {
      valuesBlockCharCount = valuesBraceClosePosition - valuesBraceOpenPosition + 1
      chunkEnd(0) = valuesBraceClosePosition + 1
    } else {
      chunkEnd(0) = bindPositions(0)
      // valuesBlockCharCount += chunks[0].length;
      valuesBlockCharCount += chunkEnd(0) - chunkStart(0)
      var i = 0
      while (i < bindPositions.length) {
        var startIndex = bindPositions(i) + 2
        val endIndex =
          if (i < bindPositions.length - 1) bindPositions(i + 1) else valuesBraceClosePosition + 1
        // Java: for (; startIndex < endIndex; startIndex++) { if (!isDigit(...)) break; }
        while (startIndex < endIndex && Character.isDigit(nativeSql.charAt(startIndex))) {
          startIndex += 1
        }
        chunkStart(i + 1) = startIndex
        chunkEnd(i + 1) = endIndex
        // valuesBlockCharCount += chunks[i + 1].length;
        valuesBlockCharCount += chunkEnd(i + 1) - chunkStart(i + 1)
        i += 1
      }
    }
    var length = nativeSql.length()
    // valuesBraceOpenPosition + valuesBlockCharCount;
    length += NativeQuery.calculateBindLength(bindPositions.length * batchSize)
    length -= NativeQuery.calculateBindLength(bindPositions.length)
    length += (valuesBlockCharCount + 1 /*comma*/ ) * (batchSize - 1 /* initial sql */ )

    // Scala: java.lang.StringBuilder as in pgjdbc (scala.collection.mutable.StringBuilder has no
    // append(CharSequence, start, end); those calls were auto-tupled into append(Object)).
    val s = new java.lang.StringBuilder(length)
    // Add query until end of values parameter block.
    var pos = 0
    if (bindPositions.length > 0 && params == null) {
      // Add the first values (...) clause, it would be values($1,..., $n), and it matches with
      // the values clause of a simple non-rewritten SQL
      s.append(nativeSql, 0, valuesBraceClosePosition + 1)
      pos = bindPositions.length + 1
    } else {
      pos = 1
      batchSize += 1 // do not use super.toString(params) as it does not work if query ends with --
      // We need to carefully add (...),(...), and we do not want to get (...) --, (...)
      // s.append(super.toString(params));
      s.append(nativeSql, 0, valuesBraceOpenPosition)
    }
    var i = 2
    while (i <= batchSize) {
      if (i > 2 || pos != 1) {
        // For "has binds" the first valuds
        s.append(',')
      }
      s.append(nativeSql, chunkStart(0), chunkEnd(0))
      var j = 1
      while (j < chunkStart.length) {
        if (params == null) {
          NativeQuery.appendBindName(s, pos)
          pos += 1
        } else {
          s.append(params.toString(pos, context))
          pos += 1
        }
        s.append(nativeSql, chunkStart(j), chunkEnd(j))
        j += 1
      }
      i += 1
    }
    // Add trailing content: final query is like original with multi values.
    // This could contain "--" comments, so it is important to add them at end.
    s.append(nativeSql, valuesBraceClosePosition + 1, nativeSql.length())
    sql = s.toString()
    // Predict length only when building sql with $1, $2, ... (that is no specific params given)
    // Java assert (disabled by default, no -ea), not executed:
    // assert params != null || s.length() == length
    //     : "Predicted length != actual: " + length + " !=" + s.length();
    sql.asInstanceOf[String]
  }

  override def toString(params: ParameterList | Null, context: SqlSerializationContext): String = {
    if (getBatchSize() < 2) {
      return super.toString(params, context)
    }
    buildNativeSql(params, context)
  }

}
