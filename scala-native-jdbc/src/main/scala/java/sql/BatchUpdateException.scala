package java.sql

/** The subclass of [[SQLException]] thrown when an error occurs during a batch
  * update operation.
  *
  * Follows the JDK class: every constructor of the JDK is present, the
  * `int[]` and `long[]` update counts are kept as defensive copies, the
  * `long[]` constructor narrows to `int` like the JDK's (`(int)` cast) and the
  * `int[]` constructors widen to `long`. A null array stays null.
  */
class BatchUpdateException(
    reason: String | Null,
    SQLState: String | Null,
    vendorCode: Int,
    updateCounts: scala.Array[Int] | Null,
    cause: Throwable | Null
) extends SQLException(
      reason.asInstanceOf[String],
      SQLState.asInstanceOf[String],
      vendorCode,
      cause.asInstanceOf[Throwable]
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
      updateCounts: scala.Array[Int] | Null
  ) = this(reason, SQLState, vendorCode, updateCounts, null)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      updateCounts: scala.Array[Int] | Null
  ) = this(reason, SQLState, 0, updateCounts, null)

  def this(reason: String | Null, updateCounts: scala.Array[Int] | Null) =
    this(reason, null, 0, updateCounts, null)

  def this(updateCounts: scala.Array[Int] | Null) =
    this(null, null, 0, updateCounts, null)

  def this() = this(null, null, 0, null: scala.Array[Int] | Null, null)

  def this(cause: Throwable | Null) =
    this(
      if (cause == null) null else cause.toString(),
      null,
      0,
      null: scala.Array[Int] | Null,
      cause
    )

  def this(updateCounts: scala.Array[Int] | Null, cause: Throwable | Null) =
    this(
      if (cause == null) null else cause.toString(),
      null,
      0,
      updateCounts,
      cause
    )

  def this(
      reason: String | Null,
      updateCounts: scala.Array[Int] | Null,
      cause: Throwable | Null
  ) = this(reason, null, 0, updateCounts, cause)

  def this(
      reason: String | Null,
      SQLState: String | Null,
      updateCounts: scala.Array[Int] | Null,
      cause: Throwable | Null
  ) = this(reason, SQLState, 0, updateCounts, cause)

  /** @since 1.8 */
  def this(
      reason: String | Null,
      SQLState: String | Null,
      vendorCode: Int,
      updateCounts: scala.Array[Long] | Null,
      cause: Throwable | Null
  ) = {
    this(reason, SQLState, vendorCode, null: scala.Array[Int] | Null, cause)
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
