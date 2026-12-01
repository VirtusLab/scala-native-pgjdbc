/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.SQLInput of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait SQLInput {
  @throws[SQLException]
  def readString(): String

  @throws[SQLException]
  def readBoolean(): Boolean

  @throws[SQLException]
  def readByte(): Byte

  @throws[SQLException]
  def readShort(): Short

  @throws[SQLException]
  def readInt(): Int

  @throws[SQLException]
  def readLong(): Long

  @throws[SQLException]
  def readFloat(): Float

  @throws[SQLException]
  def readDouble(): Double

  @throws[SQLException]
  def readBigDecimal(): java.math.BigDecimal

  @throws[SQLException]
  def readBytes(): scala.Array[Byte]

  @throws[SQLException]
  def readDate(): java.sql.Date

  @throws[SQLException]
  def readTime(): java.sql.Time

  @throws[SQLException]
  def readTimestamp(): java.sql.Timestamp

  @throws[SQLException]
  def readCharacterStream(): java.io.Reader

  @throws[SQLException]
  def readAsciiStream(): java.io.InputStream

  @throws[SQLException]
  def readBinaryStream(): java.io.InputStream

  @throws[SQLException]
  def readObject(): Object

  @throws[SQLException]
  def readRef(): Ref

  @throws[SQLException]
  def readBlob(): Blob

  @throws[SQLException]
  def readClob(): Clob

  @throws[SQLException]
  def readArray(): java.sql.Array

  @throws[SQLException]
  def wasNull(): Boolean

  @throws[SQLException]
  def readURL(): java.net.URL

  @throws[SQLException]
  def readNClob(): NClob

  @throws[SQLException]
  def readNString(): String

  @throws[SQLException]
  def readSQLXML(): SQLXML

  @throws[SQLException]
  def readRowId(): RowId

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def readObject[T](`type`: Class[T]): T =
    throw new SQLFeatureNotSupportedException("readObject not implemented")
}
