/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

/** Reported (as a warning on reads, thrown on writes) when a value is truncated for a reason other than exceeding
  * `MaxFieldSize`. The SQLState is `01004` for a read and `22001` for a write; the message is "Data truncation". Same constructors as the JDK class.
  */
class DataTruncation private (
    index: Int,
    parameter: Boolean,
    read: Boolean,
    dataSize: Int,
    transferSize: Int,
    cause: Throwable,
    construction: Int
) extends SQLWarning("Data truncation", if (read) "01004" else "22001", 0, cause, construction) {

  def this(index: Int, parameter: Boolean, read: Boolean, dataSize: Int, transferSize: Int) =
    this(index, parameter, read, dataSize, transferSize, null, SqlExceptionConstruction.WarningState)

  def this(index: Int, parameter: Boolean, read: Boolean, dataSize: Int, transferSize: Int, cause: Throwable) =
    this(
      index,
      parameter,
      read,
      dataSize,
      transferSize,
      cause,
      SqlExceptionConstruction.WarningState | SqlExceptionConstruction.WithCause
    )

  /** The index of the truncated column or parameter, or -1 if unknown. */
  def getIndex(): Int = index

  /** True if a parameter was truncated, false if a column value was. */
  def getParameter(): Boolean = parameter

  /** True if the value was truncated when read from the database. */
  def getRead(): Boolean = read

  /** The number of bytes of data that should have been transferred, or -1 if unknown. */
  def getDataSize(): Int = dataSize

  /** The number of bytes of data actually transferred, or -1 if unknown. */
  def getTransferSize(): Int = transferSize
}
