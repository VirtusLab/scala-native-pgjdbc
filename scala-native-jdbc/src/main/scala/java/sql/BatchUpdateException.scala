/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.sql.BatchUpdateException.{Cause, NoCause}

/** The subclass of [[SQLException]] thrown when an error occurs during a batch
  * update operation.
  *
  * Follows the JDK class: every constructor of the JDK is present, the
  * `int[]` and `long[]` update counts are kept as defensive copies, the
  * `long[]` constructor narrows to `int` like the JDK's (`(int)` cast) and the
  * `int[]` constructors widen to `long`. A null array stays null. Cause handling and the `DriverManager` trace
  * follow the JDK (`SqlExceptionConstruction`).
  */
class BatchUpdateException private (
    reason: String | Null,
    SQLState: String | Null,
    vendorCode: Int,
    updateCounts: scala.Array[Int] | Null,
    cause: Throwable | Null,
    construction: Int
) extends SQLException(
      reason.asInstanceOf[String],
      SQLState.asInstanceOf[String],
      vendorCode,
      cause.asInstanceOf[Throwable],
      construction
    ) {

  private var updateCountsField: scala.Array[Int] | Null =
    if (updateCounts == null) null
    else java.util.Arrays.copyOf(updateCounts, updateCounts.length)

  private var longUpdateCounts: scala.Array[Long] | Null =
    BatchUpdateException.copyUpdateCount(updateCounts)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      vendorCode: Int,
      updateCounts: scala.Array[Int] | Null,
      cause: Throwable | Null
  ) = this(reason, SQLState, vendorCode, updateCounts, cause, Cause)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      vendorCode: Int,
      updateCounts: scala.Array[Int] | Null
  ) = this(reason, SQLState, vendorCode, updateCounts, null, NoCause)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      updateCounts: scala.Array[Int] | Null
  ) = this(reason, SQLState, 0, updateCounts, null, NoCause)

  def this(reason: String | Null, updateCounts: scala.Array[Int] | Null) =
    this(reason, null, 0, updateCounts, null, NoCause)

  def this(updateCounts: scala.Array[Int] | Null) =
    this(null, null, 0, updateCounts, null, NoCause)

  def this() = this(null, null, 0, null: scala.Array[Int] | Null, null, NoCause)

  def this(cause: Throwable | Null) =
    this(
      if (cause == null) null else cause.toString(),
      null,
      0,
      null: scala.Array[Int] | Null,
      cause,
      Cause
    )

  def this(updateCounts: scala.Array[Int] | Null, cause: Throwable | Null) =
    this(
      if (cause == null) null else cause.toString(),
      null,
      0,
      updateCounts,
      cause,
      Cause
    )

  def this(
      reason: String | Null,
      updateCounts: scala.Array[Int] | Null,
      cause: Throwable | Null
  ) = this(reason, null, 0, updateCounts, cause, Cause)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      updateCounts: scala.Array[Int] | Null,
      cause: Throwable | Null
  ) = this(reason, SQLState, 0, updateCounts, cause, Cause)

  /** @since 1.8 */
  def this(
      reason: String | Null,
      SQLState: String | Null,
      vendorCode: Int,
      updateCounts: scala.Array[Long] | Null,
      cause: Throwable | Null
  ) = {
    this(reason, SQLState, vendorCode, null: scala.Array[Int] | Null, cause, Cause)
    this.longUpdateCounts =
      if (updateCounts == null) null
      else java.util.Arrays.copyOf(updateCounts, updateCounts.length)
    this.updateCountsField = BatchUpdateException.copyUpdateCount(updateCounts)
  }

  /** Retrieves the update count for each update statement in the batch update
    * that executed successfully before this exception occurred.
    */
  def getUpdateCounts(): scala.Array[Int] | Null = {
    val u = updateCountsField
    if (u == null) null else java.util.Arrays.copyOf(u, u.length)
  }

  /** Retrieves the update count for each update statement in the batch update
    * that executed successfully before this exception occurred.
    *
    * @since 1.8
    */
  def getLargeUpdateCounts(): scala.Array[Long] | Null = {
    val u = longUpdateCounts
    if (u == null) null else java.util.Arrays.copyOf(u, u.length)
  }
}

private object BatchUpdateException {
  // SqlExceptionConstruction: every JDK constructor writes "SQLState(..) vendor code(..)" before the stack trace;
  // those with a cause parameter fix the cause
  private final val NoCause = SqlExceptionConstruction.VendorBefore
  private final val Cause = SqlExceptionConstruction.VendorBefore | SqlExceptionConstruction.WithCause

  private def copyUpdateCount(uc: scala.Array[Int] | Null): scala.Array[Long] | Null = {
    if (uc == null) null
    else {
      val copy = new scala.Array[Long](uc.length)
      var i = 0
      while (i < uc.length) {
        copy(i) = uc(i).toLong
        i += 1
      }
      copy
    }
  }

  private def copyUpdateCount(uc: scala.Array[Long] | Null): scala.Array[Int] | Null = {
    if (uc == null) null
    else {
      val copy = new scala.Array[Int](uc.length)
      var i = 0
      while (i < uc.length) {
        copy(i) = uc(i).toInt
        i += 1
      }
      copy
    }
  }
}
